package de.reuschlerit.familyplaner.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Einzeiliger Text, der vollständig lesbar bleibt: passt er nicht, wird die Schrift schrittweise kleiner
 * (bis [minSize]). Erst wenn auch das nicht reicht, darf er auf eine zweite Zeile umbrechen.
 */
@Composable
fun AutoSizeText(
    text: String, modifier: Modifier = Modifier, fontSize: TextUnit, minSize: TextUnit = 12.sp,
    fontWeight: FontWeight? = null, color: Color = Color.Unspecified, style: TextStyle = LocalTextStyle.current,
) {
    var size by remember(text, fontSize) { mutableStateOf(fontSize) }
    var wrap by remember(text, fontSize) { mutableStateOf(false) }
    Text(
        text, modifier, color = color, fontSize = size, fontWeight = fontWeight, style = style,
        maxLines = if (wrap) 2 else 1, softWrap = wrap,
        onTextLayout = {
            if (!wrap && it.hasVisualOverflow) {
                if (size.value * 0.92f >= minSize.value) size = (size.value * 0.92f).sp else wrap = true
            }
        },
    )
}
