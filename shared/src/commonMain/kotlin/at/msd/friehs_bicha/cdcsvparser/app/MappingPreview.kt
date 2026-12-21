package at.msd.friehs_bicha.cdcsvparser.app

/**
 * The core's preview of a file read through a profile (`previewMapped`):
 * SIG / HDR / ROW / ERR / SUM lines, see the core's MappedCsv::preview.
 */
data class MappingPreview(
    /** The header matches the profile's detection (the file will be found again). */
    val matches: Boolean,
    /** The normalized header line: the signature to save; null = no header found. */
    val header: String?,
    val rows: List<Row>,
    val errors: List<Error>,
    val total: Int,
    val failed: Int,
    val ignored: Int,
    val assets: Int,
    val firstDate: String,
    val lastDate: String,
) {
    data class Row(
        val date: String,
        val kind: RowKind,
        val asset: String,
        val quantity: Double,
        val cash: Double,
        val fee: Double,
        val tax: Double,
        val currency: String,
        val description: String,
    )

    /** [reason]: date | amount | quantity | columns */
    data class Error(val line: Int, val reason: String)

    companion object {
        /** null = the core rejected the profile line (or returned nothing). */
        fun parse(lines: List<String>): MappingPreview? {
            if (lines.isEmpty() || lines.first() == "BAD") return null
            var matches = false
            var header: String? = null
            val rows = mutableListOf<Row>()
            val errors = mutableListOf<Error>()
            var sum: List<String>? = null
            for (line in lines) {
                val f = line.split(';')
                when (f[0]) {
                    "SIG" -> matches = f.getOrNull(1) == "1"
                    "HDR" -> header = MappingProfile.decode(line.substringAfter(';'))
                    "ROW" -> if (f.size >= 10) {
                        rows += Row(
                            date = f[1],
                            kind = RowKind.of(f[2]) ?: RowKind.IGNORE,
                            asset = MappingProfile.decode(f[3]),
                            quantity = f[4].toDoubleOrNull() ?: 0.0,
                            cash = f[5].toDoubleOrNull() ?: 0.0,
                            fee = f[6].toDoubleOrNull() ?: 0.0,
                            tax = f[7].toDoubleOrNull() ?: 0.0,
                            currency = MappingProfile.decode(f[8]),
                            description = MappingProfile.decode(f.drop(9).joinToString(";")),
                        )
                    }
                    "ERR" -> if (f.size >= 3) errors += Error(f[1].toIntOrNull() ?: 0, f[2])
                    "SUM" -> sum = f
                }
            }
            val s = sum ?: return null
            return MappingPreview(
                matches = matches,
                header = header,
                rows = rows,
                errors = errors,
                total = s.getOrNull(1)?.toIntOrNull() ?: 0,
                failed = s.getOrNull(2)?.toIntOrNull() ?: 0,
                ignored = s.getOrNull(3)?.toIntOrNull() ?: 0,
                assets = s.getOrNull(4)?.toIntOrNull() ?: 0,
                firstDate = s.getOrNull(5).orEmpty(),
                lastDate = s.getOrNull(6).orEmpty(),
            )
        }
    }
}
