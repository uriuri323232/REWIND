package com.rewind.app.engine

/**
 * השוואת שורות בין שתי גרסאות טקסט (LCS).
 * מקצרים קודם התחלה וסוף משותפים, ואז מריצים LCS על החלק השונה בלבד.
 * אם החלק השונה גדול מדי לזיכרון של מכשיר חלש, מחזירים null במקום להציג השוואה שגויה.
 */
object TextDiff {
    enum class Kind { SAME, ADDED, REMOVED, CHANGED }

    data class Line(val kind: Kind, val oldNo: Int?, val newNo: Int?, val oldText: String?, val newText: String?)

    data class Result(val lines: List<Line>, val added: Int, val removed: Int, val changed: Int)

    private const val MAX_CELLS = 1_500_000L

    fun diff(oldText: String, newText: String): Result? {
        val a = oldText.lines()
        val b = newText.lines()
        var start = 0
        while (start < a.size && start < b.size && a[start] == b[start]) start++
        var endA = a.size
        var endB = b.size
        while (endA > start && endB > start && a[endA - 1] == b[endB - 1]) { endA--; endB-- }
        val n = endA - start
        val m = endB - start
        if (n.toLong() * m.toLong() > MAX_CELLS) return null

        // dp[i][j] = LCS של a[start+i..endA) ו-b[start+j..endB)
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            dp[i][j] = if (a[start + i] == b[start + j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        }

        val raw = ArrayList<Line>(a.size + b.size)
        for (k in 0 until start) raw += Line(Kind.SAME, k + 1, k + 1, a[k], b[k])
        var i = 0
        var j = 0
        while (i < n || j < m) {
            when {
                i < n && j < m && a[start + i] == b[start + j] -> {
                    raw += Line(Kind.SAME, start + i + 1, start + j + 1, a[start + i], b[start + j]); i++; j++
                }
                j < m && (i == n || dp[i][j + 1] >= dp[i + 1][j]) -> {
                    raw += Line(Kind.ADDED, null, start + j + 1, null, b[start + j]); j++
                }
                else -> {
                    raw += Line(Kind.REMOVED, start + i + 1, null, a[start + i], null); i++
                }
            }
        }
        for (k in 0 until a.size - endA) raw += Line(Kind.SAME, endA + k + 1, endB + k + 1, a[endA + k], b[endB + k])

        // רצף של שורות שנמחקו וצמוד אליו רצף של שורות שנוספו = שורות שהשתנו.
        val out = ArrayList<Line>(raw.size)
        var p = 0
        while (p < raw.size) {
            if (raw[p].kind == Kind.SAME) { out += raw[p]; p++; continue }
            val removed = ArrayList<Line>()
            val added = ArrayList<Line>()
            while (p < raw.size && raw[p].kind != Kind.SAME) {
                if (raw[p].kind == Kind.REMOVED) removed += raw[p] else added += raw[p]
                p++
            }
            val pairs = minOf(removed.size, added.size)
            for (k in 0 until pairs) out += Line(Kind.CHANGED, removed[k].oldNo, added[k].newNo, removed[k].oldText, added[k].newText)
            for (k in pairs until removed.size) out += removed[k]
            for (k in pairs until added.size) out += added[k]
        }
        return Result(
            out,
            added = out.count { it.kind == Kind.ADDED },
            removed = out.count { it.kind == Kind.REMOVED },
            changed = out.count { it.kind == Kind.CHANGED }
        )
    }
}
