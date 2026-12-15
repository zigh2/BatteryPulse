package com.batterypulse.app.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.batterypulse.app.R
import com.batterypulse.app.data.BatteryRating
import com.batterypulse.app.data.Health

private fun gradeLabel(grade: Int): Int = when (grade) {
    Health.EXCELLENT -> R.string.rating_excellent
    Health.GOOD -> R.string.rating_good
    Health.FAIR -> R.string.rating_fair
    else -> R.string.rating_poor
}

private fun gradeColor(grade: Int): Color = when (grade) {
    Health.EXCELLENT, Health.GOOD -> Brand.Charge
    Health.FAIR -> Brand.Discharge
    else -> Brand.Hot
}

private fun factorName(id: Int): Int = when (id) {
    Health.CAPACITY -> R.string.factor_capacity
    Health.THERMAL -> R.string.factor_thermal
    Health.FULL_HOLD -> R.string.factor_full_hold
    Health.DEEP -> R.string.factor_deep
    else -> R.string.factor_cycles
}

private fun factorAdvice(id: Int): Int = when (id) {
    Health.CAPACITY -> R.string.advice_capacity
    Health.THERMAL -> R.string.advice_thermal
    Health.FULL_HOLD -> R.string.advice_full_hold
    Health.DEEP -> R.string.advice_deep
    else -> R.string.advice_cycles
}

/** The 0-100 battery rating, the parts it is made of and advice for the weakest ones. */
@Composable
fun RatingPanel(rating: BatteryRating?) {
    Panel {
        SectionTitle(stringResource(R.string.sec_rating))
        if (rating == null) {
            Text(
                stringResource(R.string.rating_needs_data), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)
            )
        } else {
            Row(Modifier.padding(top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.rating_score, rating.score), style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, color = gradeColor(rating.grade)
                )
                Text(
                    stringResource(gradeLabel(rating.grade)), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, color = gradeColor(rating.grade), modifier = Modifier.padding(start = 12.dp)
                )
            }
            rating.factors.forEach { f ->
                KeyValue(stringResource(factorName(f.id)), "${f.score} / 100")
            }
            rating.weakest.forEach { f ->
                Text(
                    "• " + stringResource(factorAdvice(f.id)), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 8.dp)
                )
            }
            Text(
                stringResource(R.string.rating_hint), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}
