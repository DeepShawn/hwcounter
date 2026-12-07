package com.deepshawn.hwcounter.ui.screens

import com.deepshawn.hwcounter.ui.liquid.LgSearchField
import com.deepshawn.hwcounter.ui.liquid.controlClick
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.deepshawn.hwcounter.ui.liquid.LgStepper
import com.deepshawn.hwcounter.ui.liquid.LgButton
import com.deepshawn.hwcounter.ui.liquid.LgSegmentedControl
import com.deepshawn.hwcounter.ui.liquid.liquidOn
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.deepshawn.hwcounter.ui.liquid.AlertDialog
import com.deepshawn.hwcounter.ui.liquid.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.cloud.CloudClient
import com.deepshawn.hwcounter.cloud.OrderOutcomeUnknownException
import com.deepshawn.hwcounter.cloud.Trade
import com.deepshawn.hwcounter.data.AppData
import com.deepshawn.hwcounter.data.AppViewModel
import com.deepshawn.hwcounter.data.SchoolClass
import com.deepshawn.hwcounter.ui.LocalKit
import com.deepshawn.hwcounter.ui.Route
import com.deepshawn.hwcounter.ui.components.Chip2
import com.deepshawn.hwcounter.ui.components.EmptyState
import com.deepshawn.hwcounter.ui.components.HCard
import com.deepshawn.hwcounter.ui.components.HTabs
import com.deepshawn.hwcounter.ui.components.Avatar
import com.deepshawn.hwcounter.ui.components.listCell
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import com.deepshawn.hwcounter.ui.components.MiuixPage
import com.deepshawn.hwcounter.ui.components.group
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.deepshawn.hwcounter.ui.liquid.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.deepshawn.hwcounter.ui.liquid.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

private fun m2(x: Double) = "%,.2f".format(x)
private fun sgn(x: Double) = (if (x > 0.005) "+" else if (x < -0.005) "-" else "") + "%,.2f".format(abs(x))
private fun day(iso: String) = iso.take(10)

/** 炒股页面的数据（从云端读取） */
internal data class TradeData(
    val me: Trade.Me,
    val prices: List<Trade.Price> = emptyList(),
    val positions: List<Trade.Position> = emptyList(),
    val fills: List<Trade.Fill> = emptyList(),
    val cash: List<Trade.CashLog> = emptyList(),
    val ranks: List<Trade.Rank> = emptyList(),
    val detailsLoaded: Boolean = false,
)

private val stockKinds = listOf("C", "A", "GC", "GA")

@Composable
private fun rememberClassPrices(prices: List<Trade.Price>, c: SchoolClass?): List<Trade.Price> =
    remember(prices, c?.id, c?.students) {
        val students = c?.students?.mapTo(HashSet()) { it.id }
        prices.filter { price ->
            price.active && (c == null || Trade.studentOf(price.symbol) in students.orEmpty() ||
                Trade.groupOf(price.symbol)?.first == c.id)
        }.sortedByDescending { it.price }
    }

/** 统计 → 股票 → 炒股 */
fun LazyListScope.tradeSections(vm: AppViewModel, data: AppData, c: SchoolClass?) {
    item(key = "trade-panel") { TradePanel(vm, data, c) }
}

@Composable
private fun TradePanel(vm: AppViewModel, data: AppData, c: SchoolClass?) {
    val kit = LocalKit.current
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    val st by vm.sync.state.collectAsState()
    val accountId = st.accountId
    var td by remember(accountId) { mutableStateOf(TradeCache.forAccount(accountId)) }
    var err by remember(accountId) { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    fun order(p: Trade.Price?, side: String) = kit.nav.push(Route.TradeOrder(p?.symbol, side))
    var tab by androidx.compose.runtime.saveable.rememberSaveable(accountId) { mutableIntStateOf(0) }
    val loggedIn = accountId != null

    LaunchedEffect(accountId, tick, tradeTick.intValue) {
        if (accountId == null) return@LaunchedEffect
        if (TradeCache.reviewOrdersFor == accountId) {
            tab = 1
            TradeCache.reviewOrdersFor = null
        }
        err = ""
        try {
            val core = loadTradeAccount(vm.sync.client, accountId)
            if (vm.sync.accountId != accountId) return@LaunchedEffect
            td = core
            TradeCache.save(core)
            val full = loadTradeHistory(vm.sync.client, core)
            if (vm.sync.accountId == accountId) {
                td = full
                TradeCache.save(full)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            err = e.message ?: "读取失败"
        }
    }

    // 核对订单只依赖自己的委托。即便排行或资金流水接口出错，也能查看下单结果。
    var orders by remember(accountId) { mutableStateOf<List<Trade.Order>?>(null) }
    var orderError by remember(accountId) { mutableStateOf("") }
    LaunchedEffect(accountId, tab, tick, tradeTick.intValue) {
        if (accountId == null || tab != 1) return@LaunchedEffect
        orderError = ""
        try {
            val rows = Trade.orders(vm.sync.client, accountId)
            if (vm.sync.accountId == accountId) orders = rows
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            orderError = e.message ?: "读取委托失败"
        }
    }

    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!loggedIn) {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("模拟炒股", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("用老师发放的模拟币（与真实货币无关）买卖信誉分、关注度“股票”：个人和小组都有，股价随班级数据变化。", fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
                    Text("· 老师：登录后在 设置 → 用户与邀请码 生成邀请码、发放模拟币\n· 学生 / 家长：点下面的按钮 → 注册 → 学生 / 家长，填写邀请码", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                    TextButton("去登录 / 注册", onClick = { kit.nav.push(Route.Auth()) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColorsPrimary())
                }
            }
            return@Column
        }
        if (err.isNotBlank()) TradeReadError(err) { tick++ }
        val d = td ?: run {
            if (err.isBlank()) Text("正在读取账户和行情…", Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center)
            return@Column
        }
        val prices = rememberClassPrices(d.prices, c)
        val priceOf = remember(d.prices) { d.prices.associateBy { it.symbol } }
        val updated = d.prices.maxOfOrNull { it.updatedAt }?.let { day(it) }

        if (!d.me.isMember) {
            // ---------- 管理员（老师） ----------
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("你是管理员", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("股价 = 各同学 / 小组的信誉分、关注度（成交价最低 1）。你的数据每次同步后自动发布最新股价，到价的限价单自动成交。" + (updated?.let { "\n最近发布：$it（共 ${d.prices.count { it.active }} 只）" } ?: "\n还没有发布过股价"), fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton("立即发布股价", onClick = {
                            scope.launch { runCatching { vm.sync.publishNow(data) }.onSuccess { kit.toast("已发布，撮合成交 $it 笔挂单"); tick++ }.onFailure { kit.toast(it.message ?: "发布失败") } }
                        }, modifier = Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
                        TextButton("用户与邀请码", onClick = { kit.nav.push(Route.Accounts) }, modifier = Modifier.weight(1f))
                    }
                }
            }
            if (d.detailsLoaded) Leaderboard(d.ranks, null)
            if (d.fills.isNotEmpty()) {
                val names = d.ranks.associate { it.userId to it.name }
                FillList("最近成交（全部用户）", d.fills, priceOf) { names[it] }
            }
            return@Column
        }

        // ---------- 普通用户 ----------
        val me = d.me
        val pos = d.positions.filter { it.qty != 0L }
        val stockValue = pos.sumOf { it.qty * (priceOf[it.symbol]?.px ?: it.avgPrice) }
        val equity = me.cash + stockValue
        val invested = if (d.detailsLoaded) d.ranks.firstOrNull { it.userId == me.userId }?.invested ?: d.cash.sumOf { it.amount } else null
        val profit = invested?.let { equity - it }
        if (me.status != "active") Text("账号已被老师停用：不能交易", color = colors.error, fontWeight = FontWeight.Bold)
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${me.name} 的账户", fontSize = 13.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.weight(1f))
                    if (liquidOn()) TextButton("刷新", { tick++ }, minHeight = 32.dp)
                    else Text("刷新", fontSize = 13.sp, color = colors.primary, modifier = Modifier.controlClick { tick++ }.padding(4.dp))
                }
                Text("总资产 ${m2(equity)}", fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                if (profit != null) Text("累计盈亏 ${sgn(profit)}" + (if (invested > 0) "（${sgn(profit / invested * 100)}%）" else ""), fontSize = 14.sp, color = if (profit >= 0) Color(0xFF16A34A) else Color(0xFFDC2626), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row {
                    Column(Modifier.weight(1f)) { Text("现金", fontSize = 11.sp, color = colors.onSurfaceVariantSummary); Text(m2(me.cash), fontWeight = FontWeight.Medium) }
                    Column(Modifier.weight(1f)) { Text("持仓市值", fontSize = 11.sp, color = colors.onSurfaceVariantSummary); Text(m2(stockValue), fontWeight = FontWeight.Medium) }
                    Column(Modifier.weight(1f)) { Text("老师发放", fontSize = 11.sp, color = colors.onSurfaceVariantSummary); Text(invested?.let(::m2) ?: "—", fontWeight = FontWeight.Medium) }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton("买入", onClick = { order(null, "buy") }, enabled = me.status == "active", modifier = Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
                    TextButton("卖出 / 做空", onClick = { order(null, "sell") }, enabled = me.status == "active", modifier = Modifier.weight(1f))
                }
                Text("股价最近更新：${updated ?: "老师还没有发布"}。做空需保留 2 倍空头市值的现金。", fontSize = 11.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(top = 6.dp))
            }
        }
        HTabs(listOf("持仓 ${pos.size}", "委托", "成交", "行情", "排行"), tab, { tab = it }, height = 36.dp)
        if (!d.detailsLoaded && (tab == 2 || tab == 4)) {
            if (err.isBlank()) Text("正在读取交易记录…", modifier = Modifier.padding(12.dp), color = colors.onSurfaceVariantSummary)
            return@Column
        }
        when (tab) {
            0 -> Section("持仓") {
                if (pos.isEmpty()) Text("还没有持仓。点“买入”开始。", fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
                pos.forEach { p ->
                    val px = priceOf[p.symbol]
                    val cur = px?.px ?: p.avgPrice
                    val pl = (cur - p.avgPrice) * p.qty
                    Row(Modifier.fillMaxWidth().controlClick { order(px, if (p.qty > 0) "sell" else "buy") }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text((px?.name ?: p.symbol) + if (p.qty < 0) "（空）" else "", fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${px?.kindLabel ?: ""} · ${abs(p.qty)} 股 · 成本 ${m2(p.avgPrice)} · 现价 ${m2(cur)}", fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(sgn(pl), fontWeight = FontWeight.Bold, color = if (pl >= 0) Color(0xFF16A34A) else Color(0xFFDC2626))
                            if (p.realized != 0.0) Text("已实现 ${sgn(p.realized)}", fontSize = 10.sp, color = colors.onSurfaceVariantSummary)
                        }
                    }
                }
            }
            1 -> Section("委托") {
                if (orderError.isNotBlank()) TradeReadError(orderError) { tick++ }
                if (orders == null && orderError.isBlank()) Text("正在读取委托…", fontSize = 13.sp)
                if (orders?.isEmpty() == true) Text("还没有委托", fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
                orders.orEmpty().forEach { o ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${if (o.side == "buy") "买入" else "卖出"} ${priceOf[o.symbol]?.name ?: o.symbol} × ${o.qty}", fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text((o.limitPrice?.let { "限价 ${m2(it)}" } ?: "市价") + " · ${day(o.createdAt)}" + (if (o.reason.isNotBlank()) " · ${o.reason}" else ""), fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
                        }
                        when (o.status) {
                            "open" -> {
                                val cancel: () -> Unit = {
                                    scope.launch { runCatching { Trade.cancel(vm.sync.client, o.id) }.onSuccess { kit.toast("已撤单"); tick++ }.onFailure { kit.toast(it.message ?: "撤单失败") } }
                                }
                                if (liquidOn()) TextButton("撤单", cancel, minHeight = 32.dp)
                                else Text("撤单", color = colors.primary, fontWeight = FontWeight.Bold, modifier = Modifier.controlClick(onClick = cancel).padding(6.dp))
                            }
                            "filled" -> Text("已成交 ${o.fillPrice?.let { m2(it) } ?: ""}", fontSize = 12.sp, color = Color(0xFF16A34A))
                            else -> Text("已撤销", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                        }
                    }
                }
            }
            2 -> {
                FillList("成交记录", d.fills, priceOf) { null }
                if (d.cash.isNotEmpty()) Section("资金记录") {
                    d.cash.forEach { l ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Text("${day(l.createdAt)} ${l.note}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(sgn(l.amount), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            3 -> Section("可交易的股票（${prices.size}）") {
                if (prices.isEmpty()) Text("老师还没有发布这个班的股价", fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
                val byKind = remember(prices) { prices.groupBy { it.kind } }
                stockKinds.forEach { k ->
                    val l = byKind[k].orEmpty()
                    if (l.isNotEmpty()) {
                        Text(Trade.kindLabel(k), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                        l.forEach { p ->
                            Row(Modifier.fillMaxWidth().controlClick { order(p, "buy") }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(m2(p.px), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                                Text("交易", color = colors.primary, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp))
                            }
                        }
                    }
                }
            }
            else -> Leaderboard(d.ranks, me.userId)
        }
    }

}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}

@Composable
private fun FillList(title: String, fills: List<Trade.Fill>, priceOf: Map<String, Trade.Price>, who: (String) -> String?) {
    val colors = MiuixTheme.colorScheme
    Section(title) {
        if (fills.isEmpty()) Text("还没有成交", fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
        fills.forEach { f ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text((who(f.userId)?.let { "$it · " } ?: "") + "${if (f.side == "buy") "买入" else "卖出"} ${priceOf[f.symbol]?.name ?: f.symbol} × ${f.qty}", fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${day(f.createdAt)} · 价格 ${m2(f.price)} · 金额 ${m2(f.amount)}", fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
                }
                if (f.realized != 0.0) Text(sgn(f.realized), fontWeight = FontWeight.Bold, color = if (f.realized >= 0) Color(0xFF16A34A) else Color(0xFFDC2626))
            }
        }
    }
}

@Composable
private fun Leaderboard(ranks: List<Trade.Rank>, me: String?) {
    val colors = MiuixTheme.colorScheme
    Section("收益排行（${ranks.size} 人）") {
        if (ranks.isEmpty()) Text("还没有用户。老师在 设置 → 用户与邀请码 生成邀请码。", fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
        ranks.forEachIndexed { i, r ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (r.userId == me) colors.primary.copy(alpha = 0.08f) else Color.Transparent).padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}", Modifier.width(28.dp), fontWeight = FontWeight.Bold, color = if (i < 3) Color(0xFFE8A400) else colors.onSurfaceVariantSummary)
                Column(Modifier.weight(1f)) {
                    Text(r.name + if (r.status != "active") "（已停用）" else "", fontWeight = FontWeight.Medium, maxLines = 1)
                    Text("总资产 ${m2(r.equity)} · 现金 ${m2(r.cash)}", fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(sgn(r.profit), fontWeight = FontWeight.Bold, color = if (r.profit >= 0) Color(0xFF16A34A) else Color(0xFFDC2626))
                    r.pct?.let { Text(sgn(it * 100) + "%", fontSize = 11.sp, color = colors.onSurfaceVariantSummary) }
                }
            }
        }
    }
}

/** 截图测试用：不连网，直接用这份行情 */
internal var tradeFake: TradeData? = null

/** 现金、行情和持仓决定能否下单，委托流水与排行榜单独读取。 */
private suspend fun loadTradeAccount(client: CloudClient, accountId: String): TradeData = coroutineScope {
    val prices = async { Trade.prices(client) }
    val me = Trade.me(client)
    check(me.userId == accountId) { "账号已切换，请重新读取行情" }
    val positions = if (me.isMember) Trade.positions(client, accountId) else emptyList()
    TradeData(me, prices.await(), positions)
}

private suspend fun loadTradeHistory(client: CloudClient, account: TradeData): TradeData = coroutineScope {
    val me = account.me
    val ranks = async { Trade.leaderboard(client) }
    if (me.isMember) {
        val fills = async { Trade.fills(client, me.userId) }
        val cash = Trade.cashLog(client, me.userId)
        account.copy(fills = fills.await(), cash = cash, ranks = ranks.await(), detailsLoaded = true)
    } else {
        val fills = Trade.fills(client, limit = 30)
        account.copy(fills = fills, ranks = ranks.await(), detailsLoaded = true)
    }
}

/** 仅在主线程使用。用服务端返回的用户 ID 核对余额、持仓和委托的归属。 */
internal object TradeCache {
    private var last: TradeData? = null
    var reviewOrdersFor: String? = null
    fun forAccount(id: String?): TradeData? = last?.takeIf { id != null && it.me.userId == id }
    fun save(data: TradeData) { last = data }
    fun clear() { last = null }
}

@Composable
private fun TradeReadError(message: String, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Text(message, color = MiuixTheme.colorScheme.error, fontSize = 13.sp)
        TextButton("重新读取", onClick = retry)
    }
}

/** 下单后让炒股页重新读取 */
internal val tradeTick = androidx.compose.runtime.mutableIntStateOf(0)

/** 选股与下单页：买入 / 卖出 / 做空 / 平空 × 市价 / 限价 */
@Composable
fun TradeOrderScreen(vm: AppViewModel, data: AppData, symbol: String?, initialSide: String) {
    val focus = LocalFocusManager.current
    val kit = LocalKit.current
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    val us = com.deepshawn.hwcounter.ui.theme.LocalUiPrefs.current.usColors
    val buyColor = if (us) Color(0xFF16A34A) else Color(0xFFE5384D)
    val sellColor = if (us) Color(0xFFE5384D) else Color(0xFF16A34A)
    val c = vm.currentClass(data)
    val st by vm.sync.state.collectAsState()
    val accountId = st.accountId
    var td by remember(accountId) { mutableStateOf(tradeFake ?: TradeCache.forAccount(accountId)) }
    var err by remember(accountId) { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    var sel by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(symbol) }
    var side by remember { mutableStateOf(initialSide) }
    var limitMode by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var qtyText by remember { mutableStateOf("10") }
    var limitText by remember { mutableStateOf("") }
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(accountId, retry) {
        if (tradeFake != null || accountId == null) return@LaunchedEffect
        err = ""
        try {
            val fresh = loadTradeAccount(vm.sync.client, accountId)
            if (vm.sync.accountId == accountId) td = fresh
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            err = e.message ?: "读取失败"
        }
    }
    val d = td
    val prices = rememberClassPrices(d?.prices.orEmpty(), c)
    val positions = remember(d?.positions) { d?.positions.orEmpty().associateBy { it.symbol } }
    val p = remember(prices, sel) { prices.firstOrNull { it.symbol == sel } }
    val kind = stockKinds[filter]
    val visiblePrices = remember(prices, kind, query) {
        val search = query.trim()
        prices.filter { it.kind == kind && search in it.name }
    }
    LaunchedEffect(p?.symbol) { if (p != null && limitText.isEmpty()) limitText = formatOrderLimit(p.px) }
    val pickerScroll = rememberLazyListState()
    val orderScroll = if (p != null) rememberLazyListState() else null

    MiuixPage(
        modifier = Modifier.imePadding(), listState = orderScroll ?: pickerScroll,
        title = p?.name ?: "选择股票", largeTitle = p?.name ?: "选择股票",
        onBack = { if (p != null && symbol == null) { sel = null; limitText = "" } else kit.nav.pop() },
    ) {
        if (err.isNotBlank()) item(key = "read-error") { TradeReadError(err) { retry++ } }
        if (d == null) {
            if (err.isBlank()) item(key = "loading") {
                Text(if (accountId == null) "请先登录后交易" else "正在读取行情…", Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center)
            }
            return@MiuixPage
        }
        if (!d.me.isMember) {
            item(key = "member-only") { Text("买卖股票需要学生或家长账号", Modifier.padding(16.dp)) }
            return@MiuixPage
        }
        val cash = d.me.cash
        if (p == null) {
            // ---------- 选股 ----------
            item(key = "search") {
                if (liquidOn()) LgSearchField(query, { query = it }, "搜索同学或小组", Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                else FormField(query, { query = it }, "", Icons.Rounded.Search, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), placeholder = "搜索同学或小组", height = 46.dp)
            }
            item(key = "kinds") {
                HTabs(listOf("个人信誉", "个人关注", "小组信誉", "小组关注"), filter, { filter = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), height = 40.dp)
            }
            val l = visiblePrices
            item(key = "count") {
                Text(
                    if (prices.isEmpty()) "老师还没有发布这个班的股价" else "${Trade.kindLabel(kind)} · ${l.size} 只 · 现金 ${m2(cash)}",
                    fontSize = 12.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
                )
            }
            if (l.isEmpty() && prices.isNotEmpty()) item(key = "none") { Text("没有找到", Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center, color = colors.onSurfaceVariantSummary) }
            l.forEachIndexed { i, x ->
                item(key = "s-${x.symbol}") {
                    val h = positions[x.symbol]?.qty ?: 0L
                    Row(
                        Modifier.listCell(i, l.size).controlClick { focus.clearFocus(); sel = x.symbol; limitText = formatOrderLimit(x.px) }.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${i + 1}", Modifier.width(26.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (i < 3) colors.primary else colors.onSurfaceVariantSummary)
                        Avatar(if (x.kind.startsWith("G")) x.name.take(1) else x.name, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(x.name, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(x.kindLabel + if (h != 0L) " · ${if (h > 0) "持有" else "做空"} ${abs(h)} 股" else "", fontSize = 12.sp, color = if (h != 0L) colors.primary else colors.onSurfaceVariantSummary, maxLines = 1)
                        }
                        Text(m2(x.px), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                        Text("›", fontSize = 20.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            item(key = "pad") { Spacer(Modifier.height(24.dp)) }
            return@MiuixPage
        }

        // ---------- 下单 ----------
        val position = positions[p.symbol]
        val h = position?.qty ?: 0L
        val px = p.px
        val qty = qtyText.toLongOrNull() ?: 0L
        val limit = if (limitMode == 1) parseOrderLimit(limitText) else null
        val usePx = estimatedOrderPrice(px, side, limit?.takeIf { it > 0.0 && it <= 100_000.0 })
        val est = qty * usePx
        val action = when {
            side == "buy" && h < 0 -> if (qty <= -h) "买入平空" else "平空并买入"
            side == "buy" -> "买入"
            h > 0 -> if (qty <= h) "卖出" else "卖出并做空"
            else -> "卖出做空"
        }
        val sideColor = if (side == "buy") buyColor else sellColor
        val cashAfter = if (side == "buy") cash - est else cash + est
        val warn = orderInputError(qty, limitMode == 1, limit)
        item(key = "quote") {
            HCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(), radius = 22.dp) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(if (p.kind.startsWith("G")) p.name.take(1) else p.name, size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.kindLabel, fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                        }
                        if (symbol == null) {
                            val choose = { sel = null; limitText = "" }
                            if (liquidOn()) TextButton("换一只", choose, minHeight = 32.dp)
                            else Text("换一只", fontSize = 13.sp, color = colors.primary, modifier = Modifier.clip(RoundedCornerShape(8.dp)).controlClick(onClick = choose).padding(6.dp))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("现价", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                    Text(m2(px), fontSize = 36.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(10.dp))
                    Row {
                        QuoteStat("持仓", if (h == 0L) "—" else (if (h < 0) "空 " else "") + "${abs(h)} 股", Modifier.weight(1f))
                        QuoteStat("成本", position?.avgPrice?.takeIf { h != 0L }?.let { m2(it) } ?: "—", Modifier.weight(1f))
                        QuoteStat("可用现金", m2(cash), Modifier.weight(1.3f))
                    }
                }
            }
        }
        item(key = "side") {
            if (liquidOn()) {
                LgSegmentedControl(
                    labels = listOf(if (h < 0) "买入平空" else "买入", if (h > 0) "卖出" else "卖出做空"),
                    selected = if (side == "buy") 0 else 1,
                    onSelect = { side = if (it == 0) "buy" else "sell" },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
                    height = 44.dp,
                    accents = listOf(buyColor, sellColor),
                )
            } else {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp)).background(colors.secondaryContainer).padding(4.dp)) {
                    listOf("buy" to (if (h < 0) "买入平空" else "买入"), "sell" to (if (h > 0) "卖出" else "卖出做空")).forEach { (k, t) ->
                        val on = side == k
                        val col = if (k == "buy") buyColor else sellColor
                        Box(
                            Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(if (on) col else Color.Transparent).controlClick { side = k },
                            contentAlignment = Alignment.Center,
                        ) { Text(t, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color.White else colors.onSurfaceVariantSummary) }
                    }
                }
            }
        }
        item(key = "type") { HTabs(listOf("市价单", "限价单"), limitMode, { limitMode = it }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), height = 40.dp) }
        item(key = "form") {
            HCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(), radius = 22.dp) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (limitMode == 1) FormField(
                        limitText, { limitText = it }, "限价", null,
                        keyboard = KeyboardType.Decimal, imeAction = ImeAction.Next, mono = true, fontSize = 18.sp,
                        hint = if (side == "buy") "股价 ≤ 限价时自动成交；可在 委托 里撤单" else "股价 ≥ 限价时自动成交；可在 委托 里撤单",
                    )
                    Column {
                        Text("数量（股）", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val decrease = { qtyText = (qty.coerceIn(1, maxOrderQuantity + 1) - 1).coerceAtLeast(1).toString() }
                            val increase = { qtyText = (qty.coerceIn(0, maxOrderQuantity - 1) + 1).toString() }
                            val liquid = liquidOn()
                            if (!liquid) StepButton("−", decrease)
                            FormField(qtyText, { qtyText = it }, "", null, Modifier.weight(1f).padding(horizontal = 10.dp), keyboard = KeyboardType.Number, imeAction = ImeAction.Done, inputDescription = "数量（股）", mono = true, fontSize = 22.sp, textAlign = TextAlign.Center)
                            if (liquid) LgStepper(decrease, increase, canDecrease = qty > 1, canIncrease = qty < maxOrderQuantity)
                            else StepButton("+", increase)
                        }
                    }
                    // 快捷数量：买入按现金，卖出按持仓，做空按保证金（2 倍空头市值）
                    val quick: List<Pair<String, Long>> = when {
                        side == "buy" && h < 0 -> listOf("平一半" to (-h + 1) / 2, "全部平空" to -h)
                        side == "buy" -> listOf(4, 3, 2, 1).map { k -> (if (k == 1) "全仓" else "1/$k") to (cash / k / usePx).toLong() }
                        h > 0 -> listOf(4, 2, 1).map { k -> (if (k == 1) "全部" else "1/$k") to (h / k) }
                        else -> listOf(4, 2, 1).map { k -> (if (k == 1) "最多" else "1/$k") to (cash / 2 / k / usePx).toLong() }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        quick.forEach { (t, n) ->
                            if (liquidOn()) {
                                TextButton(
                                    t, { qtyText = n.toString() }, Modifier.weight(1f), enabled = n > 0,
                                    minWidth = 0.dp, minHeight = 40.dp, insideMargin = PaddingValues(horizontal = 2.dp),
                                )
                            } else {
                                Box(
                                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(12.dp)).background(colors.secondaryContainer).controlClick(enabled = n > 0) { qtyText = n.toString() },
                                    contentAlignment = Alignment.Center,
                                ) { Text(t, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (n > 0) colors.onSurface else colors.onSurfaceVariantSummary.copy(alpha = 0.5f), maxLines = 1) }
                            }
                        }
                    }
                }
            }
        }
        item(key = "summary") {
            HCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(), radius = 22.dp) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryRow("操作", action, sideColor)
                    SummaryRow("价格", if (limitMode == 1) "限价 ${limit?.let { m2(it) } ?: "—"}" else "市价 ≈ ${m2(px)}")
                    SummaryRow("预估金额", if (warn == null) m2(est) else "—", bold = true)
                    SummaryRow("成交后现金", if (warn == null) m2(cashAfter) else "—", if (warn == null && cashAfter < 0) colors.error else null)
                    if (warn == null && side == "buy" && cashAfter < 0) {
                        Text("预估现金不足，能否成交以撮合时的保证金为准。", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                    }
                }
            }
        }
        item(key = "go") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                warn?.let { Text(it, fontSize = 13.sp, color = colors.error, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)) }
                if (d.me.status != "active") Text("账号已被老师停用：不能交易", fontSize = 13.sp, color = colors.error, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                BigButton("$action ${if (qty > 0) "$qty 股" else ""}".trim(), {
                    if (busy) return@BigButton
                    val submittedSide = side
                    busy = true
                    focus.clearFocus()
                    scope.launch {
                        runCatching { Trade.place(vm.sync.client, p.symbol, submittedSide, qty, limit, d.me.userId) }
                            .onSuccess { r ->
                                kit.toast(when (r.status) { "filled" -> "已成交，价格 ${r.price?.let { m2(it) } ?: ""}"; "open" -> "已挂单，到价自动成交"; else -> "未成交：${r.reason}" })
                                if (r.status == "filled" || r.status == "open") {
                                    // 成交或挂单后重新拉取账户，避免继续使用下单前的余额。
                                    TradeCache.clear()
                                    tradeTick.intValue++
                                    kit.nav.pop()
                                }
                            }
                            .onFailure {
                                if (it is CancellationException) throw it
                                if (it is OrderOutcomeUnknownException) {
                                    TradeCache.clear()
                                    TradeCache.reviewOrdersFor = accountId
                                    tradeTick.intValue++
                                    kit.nav.pop()
                                    kit.toast("未收到下单确认，请先在委托记录中核对")
                                } else kit.toast(it.message ?: "下单失败")
                            }
                        busy = false
                    }
                }, enabled = warn == null && d.me.status == "active", busy = busy, color = sideColor)
                Text(
                    "市价单按老师最近发布的股价成交。限价单达到指定价格时成交。做空需保留 2 倍空头市值的现金。模拟币与真实货币无关。",
                    fontSize = 12.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun QuoteStat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun SummaryRow(label: String, value: String, color: Color? = null, bold: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.weight(1f))
        Text(value, fontSize = if (bold) 17.sp else 14.sp, fontWeight = if (bold || color != null) FontWeight.Bold else FontWeight.Medium, color = color ?: MiuixTheme.colorScheme.onSurface, fontFamily = if (value.firstOrNull()?.isDigit() == true) FontFamily.Monospace else null)
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    if (liquidOn()) {
        LgButton(
            onClick, Modifier.size(52.dp), size = 52.dp, contentPadding = PaddingValues(0.dp),
        ) { Text(text, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.primary) }
    } else {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(MiuixTheme.colorScheme.secondaryContainer).controlClick(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Text(text, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.primary) }
    }
}

// ---------------- 管理员：用户与邀请码 ----------------

@Composable
private fun AccountAction(label: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tint = if (danger) colors.error else colors.primary
    if (liquidOn()) {
        val buttonColors = if (danger) ButtonDefaults.textButtonColors(color = tint, textColor = Color.White)
            else ButtonDefaults.textButtonColors()
        TextButton(label, onClick, modifier, minHeight = 32.dp, colors = buttonColors)
    } else {
        Text(label, color = tint, fontSize = 13.sp, modifier = Modifier.controlClick(onClick = onClick).then(modifier))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountsScreen(vm: AppViewModel, data: AppData) {
    val kit = LocalKit.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    val st by vm.sync.state.collectAsState()
    var invites by remember { mutableStateOf<List<Trade.Invite>>(emptyList()) }
    var members by remember { mutableStateOf<List<Trade.Member>>(emptyList()) }
    var ranks by remember { mutableStateOf<Map<String, Trade.Rank>>(emptyMap()) }
    var err by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var granting by remember { mutableStateOf<Trade.Member?>(null) }
    var renaming by remember { mutableStateOf<Trade.Member?>(null) }
    var removing by remember { mutableStateOf<Trade.Member?>(null) }
    var showUsed by remember { mutableStateOf(false) }

    fun act(ok: String, f: suspend () -> Unit) = scope.launch { runCatching { f() }.onSuccess { kit.toast(ok); tick++ }.onFailure { kit.toast(it.message ?: "操作失败") } }
    fun copy(text: String) {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("邀请码", text))
        kit.toast("已复制")
    }

    LaunchedEffect(st.email, tick) {
        if (st.email == null || st.member != null) return@LaunchedEffect
        runCatching {
            val c = vm.sync.client
            Triple(Trade.invites(c), Trade.members(c), Trade.leaderboard(c).associateBy { it.userId })
        }.onSuccess { (i, m, r) -> invites = i; members = m; ranks = r; err = "" }.onFailure { err = it.message ?: "读取失败" }
    }

    MiuixPage(title = "用户与邀请码", largeTitle = "用户与邀请码", onBack = { kit.nav.pop() }) {
        if (st.email == null || st.member != null) {
            item(key = "need") { EmptyState("👤", "需要老师账号", "用老师的邮箱登录后，才能生成邀请码、管理用户") }
            return@MiuixPage
        }
        item(key = "intro") {
            Text(
                "邀请码一次性有效：学生或家长在 设置 → 账号与云同步 → 注册 里选“学生 / 家长”填写邀请码，注册后只读查看你的班级数据，用你发的模拟币（与真实货币无关）炒信誉分、关注度股票。",
                fontSize = 12.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            if (err.isNotBlank()) Text(err, color = colors.error, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp))
        }
        group("邀请码", key = "invites") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton("生成邀请码", onClick = { creating = true }, modifier = Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
                    TextButton(if (showUsed) "只看未使用" else "显示全部", onClick = { showUsed = !showUsed }, modifier = Modifier.weight(1f))
                }
                val list = invites.filter { showUsed || (it.usedAt == null && !it.revoked) }
                if (list.isEmpty()) Text(if (invites.isEmpty()) "还没有邀请码" else "没有未使用的邀请码", fontSize = 13.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(vertical = 8.dp))
                val unused = list.filter { it.usedAt == null && !it.revoked }
                if (unused.size > 1) AccountAction("复制全部未使用的 ${unused.size} 个", Modifier.padding(vertical = 6.dp)) {
                    copy(unused.joinToString("\n") { it.code + if (it.note.isNotBlank()) "  ${it.note}" else "" })
                }
                list.forEach { inv ->
                    val usedBy = members.firstOrNull { it.userId == inv.usedBy }
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(inv.code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(listOfNotNull(inv.state, usedBy?.let { "→ ${it.name}" }, "注册送 ${m2(inv.initialCash)}", inv.note.takeIf { it.isNotBlank() }).joinToString(" · "), fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
                        }
                        if (inv.usedAt == null && !inv.revoked) {
                            AccountAction("复制", Modifier.padding(6.dp)) { copy(inv.code) }
                            AccountAction("作废", Modifier.padding(6.dp), danger = true) { act("已作废") { Trade.revokeInvite(vm.sync.client, inv.code) } }
                        }
                    }
                }
            }
        }
        group("用户（${members.size}）", key = "members") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (members.isEmpty()) Text("还没有用户注册", fontSize = 13.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(vertical = 8.dp))
                members.forEach { m ->
                    val r = ranks[m.userId]
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${m.name}（${m.username}）" + if (m.status != "active") " · 已停用" else "", fontWeight = FontWeight.Medium, color = if (m.status != "active") colors.onSurfaceVariantSummary else colors.onSurface)
                                Text("现金 ${m2(m.cash)}" + (r?.let { " · 总资产 ${m2(it.equity)} · 盈亏 ${sgn(it.profit)}" } ?: ""), fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
                            }
                        }
                        val actions: @Composable () -> Unit = {
                            AccountAction("发币 / 收回") { granting = m }
                            val active = m.status == "active"
                            AccountAction(if (active) "停用" else "启用") {
                                act(if (active) "已停用" else "已启用") { Trade.setStatus(vm.sync.client, m.userId, !active) }
                            }
                            AccountAction("改名") { renaming = m }
                            AccountAction("移除", danger = true) { removing = m }
                        }
                        if (liquidOn()) FlowRow(
                            Modifier.padding(top = 4.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp),
                        ) { actions() }
                        else Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 4.dp)) {
                            actions()
                        }
                    }
                }
                if (members.size > 1) TextButton("给所有用户发币", onClick = { granting = Trade.Member("*", "全部用户") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            }
        }
        group("股价", key = "publish") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("每次同步后自动按最新数据发布股价（个人关注度、个人信誉分、小组关注度、小组信誉分）；也可以现在手动发布。", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                TextButton("立即发布股价", onClick = { act("已发布股价") { vm.sync.publishNow(data) } }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), colors = ButtonDefaults.textButtonColorsPrimary())
            }
        }
    }

    if (creating) {
        var note by remember { mutableStateOf("") }
        var cash by remember { mutableStateOf("10000") }
        var count by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("生成邀请码", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(count, { count = it.filter { ch -> ch.isDigit() }.take(2) }, label = { Text("数量（1–50）") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(cash, { cash = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) }, label = { Text("注册赠送模拟币") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(note, { note = it.take(40) }, label = { Text("备注（可选，如：张三家长）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                com.deepshawn.hwcounter.ui.liquid.TextButton(onClick = {
                    val n = (count.toIntOrNull() ?: 1).coerceIn(1, 50); val m = cash.toDoubleOrNull() ?: 0.0
                    scope.launch {
                        runCatching { Trade.createInvites(vm.sync.client, note, m, n) }
                            .onSuccess { l -> copy(l.joinToString("\n") { it.code }); kit.toast("已生成 ${l.size} 个邀请码并复制"); creating = false; tick++ }
                            .onFailure { kit.toast(it.message ?: "生成失败") }
                    }
                }) { Text("生成") }
            },
            dismissButton = { com.deepshawn.hwcounter.ui.liquid.TextButton(onClick = { creating = false }) { Text("取消") } },
        )
    }
    granting?.let { m ->
        var amount by remember(m) { mutableStateOf("1000") }
        var note by remember(m) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { granting = null },
            title = { Text(if (m.userId == "*") "给所有用户发币" else "${m.name}：发币 / 收回", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (m.userId != "*") Text("当前现金 ${m2(m.cash)}", fontSize = 13.sp)
                    OutlinedTextField(amount, { amount = it.filter { ch -> ch.isDigit() || ch == '.' || ch == '-' }.take(11) }, label = { Text("金额（负数为收回）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(note, { note = it.take(40) }, label = { Text("备注（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("模拟币只用于炒股模拟，与真实货币无关。", fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
                }
            },
            confirmButton = {
                com.deepshawn.hwcounter.ui.liquid.TextButton(onClick = {
                    val a = amount.toDoubleOrNull() ?: 0.0
                    if (a == 0.0) return@TextButton
                    val targets = if (m.userId == "*") members.filter { it.status == "active" } else listOf(m)
                    act(if (a > 0) "已发放" else "已收回") { targets.forEach { Trade.grant(vm.sync.client, it.userId, a, note) } }
                    granting = null
                }) { Text("确定") }
            },
            dismissButton = { com.deepshawn.hwcounter.ui.liquid.TextButton(onClick = { granting = null }) { Text("取消") } },
        )
    }
    renaming?.let { m ->
        var name by remember(m) { mutableStateOf(m.displayName) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("改显示名", fontWeight = FontWeight.Bold) },
            text = { OutlinedTextField(name, { name = it.take(40) }, label = { Text("显示名") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { com.deepshawn.hwcounter.ui.liquid.TextButton(onClick = { act("已改名") { Trade.rename(vm.sync.client, m.userId, name) }; renaming = null }) { Text("确定") } },
            dismissButton = { com.deepshawn.hwcounter.ui.liquid.TextButton(onClick = { renaming = null }) { Text("取消") } },
        )
    }
    removing?.let { m ->
        ConfirmDialog("移除 ${m.name}？", "删除这个用户的资金、持仓、委托和成交记录，账号不能再查看你的数据。不能撤销。", "移除", { removing = null }) {
            act("已移除") { Trade.remove(vm.sync.client, m.userId) }
            removing = null
        }
    }
}
