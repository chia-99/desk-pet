package tw.deskpet

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat

/** 小計算機：支援 + − × ÷ % 與小數，照先乘除後加減 */
object Calc {
    fun eval(expr: String): Double? = runCatching {
        val p = Parser(expr.replace(",", "").replace(" ", ""))
        val v = p.expr()
        if (p.pos != p.s.length || v.isNaN() || v.isInfinite()) null else v
    }.getOrNull()

    fun format(v: Double): String {
        val bd = BigDecimal(v).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros()
        return DecimalFormat("#,##0.########").format(bd)
    }

    private class Parser(val s: String) {
        var pos = 0
        private fun peek() = s.getOrNull(pos)
        fun expr(): Double {
            var v = term()
            while (true) v = when (peek()) {
                '+' -> { pos++; v + term() }
                '−', '-' -> { pos++; v - term() }
                else -> return v
            }
        }
        private fun term(): Double {
            var v = factor()
            while (true) v = when (peek()) {
                '×', '*' -> { pos++; v * factor() }
                '÷', '/' -> { pos++; v / factor() }
                else -> return v
            }
        }
        private fun factor(): Double {
            if (peek() == '−' || peek() == '-') { pos++; return -factor() }
            if (peek() == '(') { pos++; val v = expr(); require(peek() == ')'); pos++; return pct(v) }
            val start = pos
            while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
            require(pos > start)
            return pct(s.substring(start, pos).toDouble())
        }
        private fun pct(v: Double): Double { var r = v; while (peek() == '%') { pos++; r /= 100 }; return r }
    }
}
