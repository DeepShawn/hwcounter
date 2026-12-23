-- 只在 tests/mock_supabase.sql 创建的本地测试库运行。
begin;
set local plpgsql.check_asserts = on;
insert into auth.users (id, email) values
  ('11111111-0000-0000-0000-000000000001', 'teacher@example.invalid'),
  ('11111111-0000-0000-0000-000000000002', 'member@example.invalid');
insert into public.hw_members (user_id, admin_id, username, cash)
values ('11111111-0000-0000-0000-000000000002', '11111111-0000-0000-0000-000000000001', 'fixture', 143881559.33);
insert into public.hw_prices (admin_id, symbol, name, kind, price)
values ('11111111-0000-0000-0000-000000000001', 'A:fixture', '测试', 'A', 51.51);

set local role authenticated;
set local request.jwt.claims = '{"sub":"11111111-0000-0000-0000-000000000002","role":"authenticated"}';
do $$
declare
  res jsonb;
  q bigint;
begin
  foreach q in array array[null, 0, -1] loop
    begin
      perform public.hw_place_order('A:fixture', 'buy', q);
      raise exception '错误接受股数 %', q;
    exception when raise_exception then
      if sqlerrm <> '数量须为正整数' then raise; end if;
    end;
  end loop;

  -- 做空、平空、全仓买入、卖出各一笔，不拆单。
  res := public.hw_place_order('A:fixture', 'sell', 1396637);
  assert res->>'status' = 'filled';
  assert (select qty = 1396637 and amount = 71940771.87 and cash_after = 215822331.20
          from public.hw_trades where order_id = (res->>'id')::bigint);
  assert (select qty = -1396637 from public.hw_positions where symbol = 'A:fixture');
  assert public.hw_place_order('A:fixture', 'buy', 1396637)->>'status' = 'filled';
  assert public.hw_place_order('A:fixture', 'buy', 2793274)->>'status' = 'filled';
  assert (select cash = 15.59 from public.hw_members where user_id = auth.uid());
  assert public.hw_place_order('A:fixture', 'sell', 2793274)->>'status' = 'filled';
  assert (select count(*) = 4 from public.hw_trades where symbol = 'A:fixture');

  res := public.hw_place_order('A:fixture', 'buy', 2793275);
  assert res->>'status' = 'cancelled' and res->>'reason' like '资金不足%';
  res := public.hw_place_order('A:fixture', 'sell', 2793275);
  assert res->>'status' = 'cancelled' and res->>'reason' like '资金不足%';
  assert (select qty = 0 from public.hw_positions where symbol = 'A:fixture');
  assert (select cash = 143881559.33 from public.hw_members where user_id = auth.uid());

  -- 单笔股数加上已有持仓超出 bigint 时，后续正常限价单仍可成交。
  assert public.hw_place_order('A:fixture', 'buy', 1)->>'status' = 'filled';
  assert public.hw_place_order('A:fixture', 'buy', 9223372036854775807, 50)->>'status' = 'open';
  assert public.hw_place_order('A:fixture', 'buy', 1396637, 50)->>'status' = 'open';
end $$;
reset role;

update public.hw_prices set price = 50 where symbol = 'A:fixture';
do $$
begin
  assert hw_private.match_orders('11111111-0000-0000-0000-000000000001') = 1;
  assert (select status = 'cancelled' and reason = '持仓或金额超出可记录范围'
          from public.hw_orders where symbol = 'A:fixture' and qty = 9223372036854775807);
  assert (select status = 'filled' and fill_price = 50
          from public.hw_orders where symbol = 'A:fixture' and limit_price = 50 and qty = 1396637);
  assert (select qty = 1396638 from public.hw_positions where symbol = 'A:fixture');
  assert not has_function_privilege('anon', 'public.hw_place_order(text,text,bigint,numeric)', 'execute');
  assert not has_function_privilege('authenticated', 'hw_private.execute(uuid,uuid,text,text,bigint,numeric,bigint)', 'execute');
end $$;
rollback;
