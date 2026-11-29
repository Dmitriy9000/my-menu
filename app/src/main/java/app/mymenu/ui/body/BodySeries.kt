package app.mymenu.ui.body

import androidx.annotation.StringRes
import app.mymenu.R
import app.mymenu.domain.BodyMeasurement

/** Body values that can be charted over time. */
internal enum class BodySeries(@StringRes val label: Int, @StringRes val unit: Int, val decimals: Int, val pick: (BodyMeasurement) -> Double?) {
    WEIGHT(R.string.body_weight, R.string.unit_kg, 1, { it.weight.takeIf { w -> w > 0 } }),
    BODY_FAT(R.string.metric_body_fat, R.string.unit_percent, 1, { it.pbf }),
    MUSCLE(R.string.metric_smm, R.string.unit_kg, 1, { it.smm }),
    FAT_MASS(R.string.metric_fat_mass, R.string.unit_kg, 1, { it.fatMass }),
}
