-- 已安装 003_trading.sql 的数据库升级。替换原函数，保留原有权限、频率限制与保证金检查。
-- 不改动订单、持仓和资金记录。
create or replace function hw_private.execute(p_user uuid, p_admin uuid, p_symbol text, p_side text, p_qty bigint, p_price numeric, p_order bigint)
returns text language plpgsql security definer set search_path = '' as $$
declare
  m public.hw_members; pos public.hw_positions;
  oldq bigint; newq bigint; avg numeric; realized numeric := 0; delta bigint; closing bigint;
  newcash numeric; before numeric; after numeric;
begin
  select * into m from public.hw_members where user_id = p_user and admin_id = p_admin for update;
  if m.user_id is null or m.status <> 'active' then return '账号不可交易'; end if;
  select * into pos from public.hw_positions where user_id = p_user and symbol = p_symbol for update;
  oldq := coalesce(pos.qty, 0); avg := coalesce(pos.avg_price, 0);
  delta := case when p_side = 'buy' then p_qty else -p_qty end;
  newq := oldq + delta;
  newcash := m.cash - delta * p_price;
  -- 持仓均价与已实现盈亏
  if oldq = 0 or sign(oldq) = sign(delta) then
    avg := (abs(oldq) * avg + abs(delta) * p_price) / abs(newq);
  else
    closing := least(abs(oldq), abs(delta));
    realized := closing * (p_price - avg) * sign(oldq);
    if abs(delta) > abs(oldq) then avg := p_price; elsif newq = 0 then avg := 0; end if;
  end if;
  -- 保证金检查
  before := hw_private.margin(p_user, p_admin, m.cash);
  insert into public.hw_positions (user_id, admin_id, symbol, qty, avg_price, realized, updated_at)
  values (p_user, p_admin, p_symbol, newq, avg, realized, now())
  on conflict (user_id, symbol) do update set qty = excluded.qty, avg_price = excluded.avg_price,
    realized = public.hw_positions.realized + excluded.realized, updated_at = now();
  after := hw_private.margin(p_user, p_admin, newcash);
  if after < 0 and after < before then
    raise exception 'HW_MARGIN';
  end if;
  update public.hw_members set cash = newcash where user_id = p_user;
  insert into public.hw_trades (user_id, admin_id, symbol, side, qty, price, amount, realized, cash_after, order_id)
  values (p_user, p_admin, p_symbol, p_side, p_qty, p_price, p_qty * p_price, realized, newcash, p_order);
  return null;
exception
when numeric_value_out_of_range then
  -- 只回滚当前委托，避免超出存储精度的挂单阻塞后续撮合。
  return '持仓或金额超出可记录范围';
when raise_exception then
  if sqlerrm = 'HW_MARGIN' then return '资金不足（做空需要保留 2 倍空头市值的现金）'; end if;
  raise;
end $$;

-- 下单：p_limit 为空是市价单（立即按当前价成交）；限价单在价格到了时自动成交（买入：价格 ≤ 限价；卖出：价格 ≥ 限价）
create or replace function public.hw_place_order(p_symbol text, p_side text, p_qty bigint, p_limit numeric default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid(); adm uuid := hw_private.my_admin(); pr public.hw_prices; px numeric; oid bigint; err text;
begin
  if uid is null then raise exception 'NOT_AUTHENTICATED' using errcode = '28000'; end if;
  if adm is null then raise exception '只有普通用户能交易（或账号已停用）'; end if;
  if p_side not in ('buy', 'sell') then raise exception '方向不对'; end if;
  if p_qty is null or p_qty < 1 then raise exception '数量须为正整数'; end if;
  if p_limit is not null and (p_limit <= 0 or p_limit > 100000) then raise exception '限价不合理'; end if;
  select * into pr from public.hw_prices where admin_id = adm and symbol = p_symbol;
  if pr.symbol is null or not pr.active then raise exception '没有这只股票或已停牌'; end if;
  px := greatest(pr.price, 1);
  insert into public.hw_orders (user_id, admin_id, symbol, side, qty, limit_price)
  values (uid, adm, p_symbol, p_side, p_qty, p_limit) returning id into oid;
  if p_limit is null or (p_side = 'buy' and px <= p_limit) or (p_side = 'sell' and px >= p_limit) then
    err := hw_private.execute(uid, adm, p_symbol, p_side, p_qty, px, oid);
    if err is null then
      update public.hw_orders set status = 'filled', fill_price = px, done_at = now() where id = oid;
      return jsonb_build_object('id', oid, 'status', 'filled', 'price', px);
    end if;
    update public.hw_orders set status = 'cancelled', reason = err, done_at = now() where id = oid;
    return jsonb_build_object('id', oid, 'status', 'cancelled', 'reason', err);
  end if;
  return jsonb_build_object('id', oid, 'status', 'open');
end $$;
