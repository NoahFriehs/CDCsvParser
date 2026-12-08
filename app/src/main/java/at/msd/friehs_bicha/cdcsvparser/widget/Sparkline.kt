package at.msd.friehs_bicha.cdcsvparser.widget

/**
 * The sparkline's geometry (pure, JVM-tested): Glance has no canvas, so
 * the line is drawn into a bitmap from these points.
 */
object Sparkline {

    /**
     * [values] spread over [width] x [height] pixels inside [pad]:
     * x0, y0, x1, y1, ... (y grows downwards, the highest value on top).
     * A flat series sits in the middle. Fewer than two values = no line.
     */
    fun points(values: List<Double>, width: Float, height: Float, pad: Float): FloatArray {
        if (values.size < 2) return FloatArray(0)
        val min = values.min()
        val max = values.max()
        val span = max - min
        val innerW = width - 2 * pad
        val innerH = height - 2 * pad
        val out = FloatArray(values.size * 2)
        for ((i, v) in values.withIndex()) {
            out[2 * i] = pad + innerW * i / (values.size - 1)
            out[2 * i + 1] = if (span == 0.0) {
                height / 2
            } else {
                pad + (innerH * (1.0 - (v - min) / span)).toFloat()
            }
        }
        return out
    }
}
