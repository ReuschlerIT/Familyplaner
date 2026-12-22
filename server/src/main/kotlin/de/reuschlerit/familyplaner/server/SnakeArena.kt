package de.reuschlerit.familyplaner.server

import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.*
import kotlin.random.Random

// ============================================================================
// 0.19.0: Schlangen-Party – Live-Spielfeld je Familie. Der Server rechnet (20 Takte/s) und schickt jedem
// Gerät 10-mal pro Sekunde den sichtbaren Ausschnitt. Die App sendet nur Lenkwinkel und Turbo.
// Sind wenige Menschen da, spielen Computer-Schlangen mit.
// ============================================================================

class SnakeWorld(private val random: Random = Random.Default) {
    companion object {
        const val R = 1400.0
        const val SEG = 16.0
        const val SPEED = 165.0
        const val BOOST = 310.0
        const val START_LEN = 20.0
        const val MIN_BOOST_LEN = 24.0
        const val FOOD_BASE = 320
        const val PLAYERS_WITH_BOTS = 5
        val BOT_NAMES = listOf("Robo-Raupe", "Zickzack", "Schlängel", "Flitzi", "Kringel", "Wusel")
        val BOT_COLORS = listOf("#f97316", "#06b6d4", "#a855f7", "#eab308", "#ec4899", "#84cc16")
        fun radius(len: Double) = 8.0 + min(14.0, len / 40.0)
        fun segments(len: Double) = (8 + len / 4).toInt()
    }

    class Food(val x: Double, val y: Double, val color: Int, val value: Int)

    class Snake(val id: String, val memberId: String?, val name: String, val color: String, val bot: Boolean) {
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        var angle = 0.0
        var target = 0.0
        var boost = false
        var len = START_LEN
        var alive = true
        var boostDrop = 0.0
        var botTurn = 0.0
        val headX get() = xs[0]
        val headY get() = ys[0]
    }

    data class Death(val snakeId: String, val memberId: String?, val by: String?, val len: Int)

    val snakes = LinkedHashMap<String, Snake>()
    val food = ArrayList<Food>()
    private var nextId = 1
    private val botRespawn = HashMap<Int, Double>()

    fun humans() = snakes.values.count { !it.bot }

    fun spawn(memberId: String?, name: String, color: String, bot: Boolean): Snake {
        val s = Snake("s${nextId++}", memberId, name, color, bot)
        // Freien Platz suchen (weg von anderen Köpfen)
        var bx = 0.0; var by = 0.0; var bestD = -1.0
        repeat(12) {
            val a = random.nextDouble(0.0, 2 * PI); val d = sqrt(random.nextDouble()) * (R - 300)
            val x = cos(a) * d; val y = sin(a) * d
            val near = snakes.values.filter { it.alive }.minOfOrNull { hypot(it.headX - x, it.headY - y) } ?: 1e9
            if (near > bestD) { bestD = near; bx = x; by = y }
        }
        s.angle = atan2(-by, -bx) + random.nextDouble(-0.6, 0.6)
        s.target = s.angle
        repeat(segments(s.len)) { i -> s.xs.add(bx - cos(s.angle) * SEG * i); s.ys.add(by - sin(s.angle) * SEG * i) }
        snakes[s.id] = s
        return s
    }

    fun remove(id: String) { snakes.remove(id) }

    /** Ein Takt. Liefert die Schlangen, die in diesem Takt ausgeschieden sind. */
    fun step(dt: Double, time: Double): List<Death> {
        topUpFood()
        manageBots(time)
        val alive = snakes.values.filter { it.alive }
        alive.filter { it.bot }.forEach { steerBot(it, dt) }
        for (s in alive) move(s, dt)
        val deaths = ArrayList<Death>()
        for (s in alive) {
            val r = radius(s.len)
            if (hypot(s.headX, s.headY) > R - r) { deaths += kill(s, null); continue }
            val killer = alive.firstOrNull { o -> o !== s && o.alive && hits(s, o) }
            if (killer != null) deaths += kill(s, killer.name)
        }
        // Fressen
        for (s in snakes.values) if (s.alive) {
            val reach = radius(s.len) + 10
            val it = food.iterator()
            while (it.hasNext()) {
                val f = it.next()
                if (abs(f.x - s.headX) < reach && abs(f.y - s.headY) < reach && hypot(f.x - s.headX, f.y - s.headY) < reach) {
                    s.len += f.value; it.remove()
                }
            }
        }
        snakes.values.removeIf { !it.alive }
        return deaths
    }

    private fun hits(s: Snake, o: Snake): Boolean {
        val lim = radius(s.len) * 0.6 + radius(o.len) * 0.9
        val lim2 = lim * lim
        // Grob vorab: Kopf weit weg vom ganzen Körper?
        for (i in 1 until o.xs.size) {
            val dx = o.xs[i] - s.headX; val dy = o.ys[i] - s.headY
            if (dx * dx + dy * dy < lim2) return true
        }
        return false
    }

    private fun kill(s: Snake, by: String?): Death {
        s.alive = false
        val n = s.xs.size
        val per = ((s.len * 0.7) / max(1, n / 2)).roundToInt().coerceIn(1, 10)
        for (i in 0 until n step 2) {
            food += Food(s.xs[i] + random.nextDouble(-6.0, 6.0), s.ys[i] + random.nextDouble(-6.0, 6.0), random.nextInt(8), per)
        }
        return Death(s.id, s.memberId, by, s.len.toInt())
    }

    private fun move(s: Snake, dt: Double) {
        // Lenken (große Schlangen drehen langsamer)
        val turn = (4.2 - min(2.0, s.len / 300.0)) * dt
        var d = s.target - s.angle
        while (d > PI) d -= 2 * PI
        while (d < -PI) d += 2 * PI
        s.angle += d.coerceIn(-turn, turn)
        val boosting = s.boost && s.len > MIN_BOOST_LEN
        val v = if (boosting) BOOST else SPEED
        if (boosting) {
            s.len -= 6.0 * dt
            s.boostDrop += dt
            if (s.boostDrop > 0.25) {
                s.boostDrop = 0.0
                food += Food(s.xs.last(), s.ys.last(), random.nextInt(8), 1)
            }
        }
        s.xs[0] += cos(s.angle) * v * dt
        s.ys[0] += sin(s.angle) * v * dt
        if (s.xs.size < 2 || hypot(s.xs[0] - s.xs[1], s.ys[0] - s.ys[1]) >= SEG) {
            s.xs.add(1, s.xs[0]); s.ys.add(1, s.ys[0])
        }
        val want = segments(s.len)
        while (s.xs.size > want && s.xs.size > 2) { s.xs.removeAt(s.xs.size - 1); s.ys.removeAt(s.ys.size - 1) }
    }

    private fun topUpFood() {
        val want = FOOD_BASE + 40 * snakes.size
        var tries = 0
        while (food.size < want && tries++ < 40) {
            val a = random.nextDouble(0.0, 2 * PI); val d = sqrt(random.nextDouble()) * (R - 40)
            val big = random.nextInt(20) == 0
            food += Food(cos(a) * d, sin(a) * d, random.nextInt(8), if (big) random.nextInt(4, 8) else random.nextInt(1, 3))
        }
        if (food.size > want * 3) food.subList(0, food.size - want * 3).clear()
    }

    private fun manageBots(time: Double) {
        val want = max(0, PLAYERS_WITH_BOTS - humans()).coerceAtMost(4)
        val bots = snakes.values.filter { it.bot }
        if (bots.size > want) bots.take(bots.size - want).forEach { snakes.remove(it.id) }
        for (slot in 0 until want) {
            val name = BOT_NAMES[slot]
            if (snakes.values.any { it.bot && it.name == name }) continue
            val due = botRespawn.getOrPut(slot) { time }
            if (time >= due) { spawn(null, name, BOT_COLORS[slot], true); botRespawn[slot] = time + 3.0 }
        }
    }

    private fun steerBot(s: Snake, dt: Double) {
        val hx = s.headX; val hy = s.headY
        var tx = Double.NaN; var ty = 0.0
        // Wand meiden
        if (hypot(hx, hy) > R - 220) { tx = 0.0; ty = 0.0 }
        // Andere Körper vor dem Kopf meiden
        if (tx.isNaN()) {
            val ax = hx + cos(s.angle) * 70; val ay = hy + sin(s.angle) * 70
            val danger = snakes.values.any { o -> o !== s && o.alive && (0 until o.xs.size step 2).any { i -> hypot(o.xs[i] - ax, o.ys[i] - ay) < 40 } }
            if (danger) { s.target = s.angle + (if (random.nextBoolean()) 1.6 else -1.6); s.boost = false; return }
        }
        if (tx.isNaN()) {
            val f = food.minByOrNull { (it.x - hx) * (it.x - hx) + (it.y - hy) * (it.y - hy) - it.value * 900.0 }
            if (f != null && hypot(f.x - hx, f.y - hy) < 450) { tx = f.x; ty = f.y }
        }
        if (tx.isNaN()) {
            s.botTurn += dt
            if (s.botTurn > 1.5) { s.botTurn = 0.0; s.target = s.angle + random.nextDouble(-1.2, 1.2) }
        } else s.target = atan2(ty - hy, tx - hx)
        s.boost = s.len > 60 && random.nextInt(200) == 0 || (s.boost && random.nextInt(30) != 0 && s.len > 40)
    }
}

/** Ein Live-Spielfeld je Familie mit allen verbundenen Geräten. */
class SnakeHub {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val arenas = ConcurrentHashMap<String, Arena>()

    private class Conn(val memberId: String, val name: String, val color: String, val session: DefaultWebSocketSession) {
        @Volatile var snakeId: String? = null
        @Volatile var dead: SnakeWorld.Death? = null
        @Volatile var best = 0
        @Volatile var lastX = 0.0
        @Volatile var lastY = 0.0
        var msgs = 0
        var msgWindow = 0L
    }

    private sealed class Input {
        class Join(val c: Conn) : Input()
        class Leave(val c: Conn) : Input()
        class Steer(val c: Conn, val a: Double, val b: Boolean) : Input()
    }

    private inner class Arena(val familyId: String) {
        val world = SnakeWorld()
        val conns = ConcurrentHashMap.newKeySet<Conn>()
        val inputs = ConcurrentLinkedQueue<Input>()
        var job: Job? = null

        fun start() {
            if (job?.isActive == true) return
            job = scope.launch {
                var t = 0.0
                var tick = 0
                var idle = 0
                while (isActive) {
                    val began = System.nanoTime()
                    drain()
                    val deaths = world.step(0.05, t)
                    deaths.forEach { d -> conns.firstOrNull { it.snakeId == d.snakeId }?.let { c -> c.dead = d; c.snakeId = null } }
                    t += 0.05
                    if (tick++ % 2 == 0) broadcast()
                    idle = if (conns.isEmpty()) idle + 1 else 0
                    if (idle > 20 * 60) { arenas.remove(familyId, this@Arena); break }
                    val spent = (System.nanoTime() - began) / 1_000_000
                    delay((50 - spent).coerceAtLeast(5))
                }
            }
        }

        private fun drain() {
            while (true) {
                when (val i = inputs.poll() ?: break) {
                    is Input.Join -> {
                        i.c.snakeId?.let { world.remove(it) }
                        // Pro Person nur eine Schlange (z. B. zweites Gerät)
                        conns.filter { it !== i.c && it.memberId == i.c.memberId }.forEach { o -> o.snakeId?.let { world.remove(it) }; o.snakeId = null }
                        i.c.snakeId = world.spawn(i.c.memberId, i.c.name, i.c.color, false).id
                        i.c.dead = null
                    }
                    is Input.Leave -> { i.c.snakeId?.let { world.remove(it) }; i.c.snakeId = null }
                    is Input.Steer -> world.snakes[i.c.snakeId ?: continue]?.let { s ->
                        if (i.a.isFinite()) s.target = i.a
                        s.boost = i.b
                    }
                }
            }
        }

        private fun broadcast() {
            val snakesJson = buildJsonArray {
                world.snakes.values.forEach { s ->
                    addJsonObject {
                        put("id", s.id); put("n", s.name); put("c", s.color); put("bot", s.bot)
                        put("l", s.len.toInt()); put("b", s.boost && s.len > SnakeWorld.MIN_BOOST_LEN)
                        putJsonArray("p") { for (i in s.xs.indices) { add(s.xs[i].roundToInt()); add(s.ys[i].roundToInt()) } }
                    }
                }
            }
            val top = buildJsonArray {
                world.snakes.values.sortedByDescending { it.len }.take(8).forEach { s ->
                    addJsonObject { put("n", s.name); put("c", s.color); put("l", s.len.toInt()); put("bot", s.bot) }
                }
            }
            for (c in conns) {
                val me = c.snakeId?.let { world.snakes[it] }
                if (me != null) { c.lastX = me.headX; c.lastY = me.headY; c.best = max(c.best, me.len.toInt()) }
                val view = 1400.0 + (me?.len ?: 0.0)
                val food = buildJsonArray {
                    world.food.forEach { f ->
                        if (abs(f.x - c.lastX) < view && abs(f.y - c.lastY) < view) addJsonArray { add(f.x.roundToInt()); add(f.y.roundToInt()); add(f.color); add(f.value) }
                    }
                }
                val msg = buildJsonObject {
                    put("me", me?.id)
                    put("r", SnakeWorld.R.toInt())
                    put("snakes", snakesJson)
                    put("food", food)
                    put("top", top)
                    put("best", c.best)
                    c.dead?.let { d -> putJsonObject("dead") { put("by", d.by); put("l", d.len) } } ?: put("dead", JsonNull)
                }.toString()
                scope.launch { runCatching { c.session.send(Frame.Text(msg)) } }
            }
        }
    }

    /** Verbindung eines Geräts. Liefert eine Funktion für eingehende Texte und eine zum Abmelden. */
    fun connect(familyId: String, memberId: String, name: String, color: String, session: DefaultWebSocketSession): Pair<(String) -> Unit, () -> Unit> {
        val arena = arenas.computeIfAbsent(familyId) { Arena(it) }
        val c = Conn(memberId, name.take(24), color, session)
        arena.conns.add(c)
        arena.start()
        val onText: (String) -> Unit = handler@{ text ->
            val now = System.currentTimeMillis()
            if (now - c.msgWindow > 1000) { c.msgWindow = now; c.msgs = 0 }
            if (++c.msgs > 40 || text.length > 200) return@handler
            val o = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return@handler
            when (o["t"]?.jsonPrimitive?.contentOrNull) {
                "join" -> arena.inputs.add(Input.Join(c))
                "leave" -> arena.inputs.add(Input.Leave(c))
                "steer" -> arena.inputs.add(Input.Steer(c, o["a"]?.jsonPrimitive?.doubleOrNull ?: return@handler, o["b"]?.jsonPrimitive?.booleanOrNull ?: false))
            }
        }
        return onText to { arena.inputs.add(Input.Leave(c)); arena.conns.remove(c) }
    }
}
