import com.example.jarvis.llm.LlamaNative
import com.example.jarvis.llm.TokenCallback

fun collect(handle: Long, prompt: String, max: Int, temp: Float, stops: Array<String>, cancelAfter: Int = -1): Pair<String, Int> {
    val sb = StringBuilder()
    var calls = 0
    val reason = LlamaNative.generate(handle, prompt, max, temp, 0.9f, 42, stops, TokenCallback { text ->
        sb.append(text)
        calls++
        !(cancelAfter in 1..calls)
    })
    return sb.toString() to reason
}

fun check(name: String, ok: Boolean, detail: String = "") {
    println((if (ok) "PASS " else "FAIL ") + name + (if (detail.isNotEmpty()) "  [$detail]" else ""))
    if (!ok) failures++
}

var failures = 0

fun main(args: Array<String>) {
    val path = args[0]
    val h = LlamaNative.load(path, 256, 2)
    check("load returns handle", h != 0L, "handle=$h")

    val (greedy, r1) = collect(h, "hello", 24, 0f, emptyArray())
    check("greedy generation runs", r1 == LlamaNative.REASON_MAX_TOKENS || r1 == LlamaNative.REASON_END, "reason=$r1 text=«${greedy.take(60)}»")
    check("greedy is deterministic", collect(h, "hello", 24, 0f, emptyArray()).first == greedy)

    val (sampled, r2) = collect(h, "hello", 24, 0.8f, emptyArray())
    check("sampling runs with temperature", r2 == LlamaNative.REASON_MAX_TOKENS || r2 == LlamaNative.REASON_END, "reason=$r2 len=${sampled.length}")

    if (greedy.length >= 6) {
        val stop = greedy.substring(3, 6)
        val (cut, r3) = collect(h, "hello", 24, 0f, arrayOf(stop))
        check("stop string cuts output", !cut.contains(stop) && greedy.startsWith(cut), "stop=«$stop» cut=«${cut.take(40)}»")
        check("stop string gives END reason", r3 == LlamaNative.REASON_END, "reason=$r3")
    } else {
        println("SKIP stop string (greedy output too short: ${greedy.length})")
    }

    val (partial, r4) = collect(h, "hello", 24, 0f, emptyArray(), cancelAfter = 3)
    check("callback returning false cancels", r4 == LlamaNative.REASON_CANCELLED, "reason=$r4 text=«$partial»")

    try {
        collect(h, "a".repeat(2000), 24, 0f, emptyArray())
        check("too-long prompt raises error", false, "no exception")
    } catch (e: IllegalStateException) {
        check("too-long prompt raises error", true, e.message ?: "")
    }

    LlamaNative.free(h)
    val h2 = LlamaNative.load(path, 256, 2)
    check("reload after free works", h2 != 0L)
    LlamaNative.free(h2)

    try {
        LlamaNative.load("/nonexistent.gguf", 256, 2)
        check("bad path raises error", false)
    } catch (e: IllegalStateException) {
        check("bad path raises error", true, e.message ?: "")
    }

    println(if (failures == 0) "ALL PASSED" else "FAILURES: $failures")
    kotlin.system.exitProcess(if (failures == 0) 0 else 1)
}
