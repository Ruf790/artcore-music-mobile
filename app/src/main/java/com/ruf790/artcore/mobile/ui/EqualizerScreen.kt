package com.ruf790.artcore.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.logic.EQ_FREQS
import com.ruf790.artcore.mobile.logic.EqSettings
import com.ruf790.artcore.mobile.logic.freqLabel
import java.util.Locale

/**
 * The equalizer, like AIMP's: on/off in the header, the presets as chips, the preamp and ten bands
 * (31 Hz … 16 kHz, ±20 dB). Moving a band makes it "Own"; a double tap puts a band back to 0.
 */
@Composable
fun EqualizerScreen(eq: EqSettings, actions: Actions, onBack: () -> Unit) {
    val p = LocalPalette.current
    val presets = actions.presets
    Column(Modifier.fillMaxSize().background(p.bg)) {
        StatusBarStrip()
        RedHeader(stringResource(R.string.equalizer), onBack, back = true) {
            Switch(checked = eq.enabled, onCheckedChange = { actions.setEq(eq.copy(enabled = it)) },
                colors = SwitchDefaults.colors(checkedThumbColor = p.red, checkedTrackColor = Color.White,
                    uncheckedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = 0.35f),
                    uncheckedBorderColor = Color.Transparent, checkedBorderColor = Color.Transparent),
                modifier = Modifier.padding(end = 12.dp))
        }
        // the presets
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(stringResource(R.string.eq_own), eq.preset < 0) { actions.setEq(eq.copy(enabled = true, preset = -1)) }
            presets.forEachIndexed { i, name ->
                Chip(name, eq.preset == i) { actions.setEq(actions.preset(i)) }
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp, vertical = 8.dp)) {
            // preamp, then a gap, then the bands
            Band(stringResource(R.string.eq_preamp), eq.preamp, eq.enabled, highlight = true) {
                actions.setEq(eq.copy(enabled = true, preamp = it))
            }
            Spacer(Modifier.padding(horizontal = 4.dp).width(1.dp).fillMaxHeight().padding(vertical = 30.dp).background(p.line))
            eq.bands.forEachIndexed { i, v ->
                Band(freqLabel(EQ_FREQS[i]), v, eq.enabled, modifier = Modifier.weight(1f)) { nv ->
                    actions.setEq(eq.copy(enabled = true, preset = -1, bands = eq.bands.toMutableList().also { it[i] = nv }))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.End) {
            Text(stringResource(R.string.eq_reset), color = p.red, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { actions.setEq(EqSettings(eq.enabled)) }
                    .padding(horizontal = 12.dp, vertical = 8.dp))
        }
        Text(stringResource(R.string.eq_hint), color = p.text2, fontSize = 12.sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun Band(label: String, value: Float, enabled: Boolean, modifier: Modifier = Modifier, highlight: Boolean = false,
                 onChange: (Float) -> Unit) {
    val p = LocalPalette.current
    Column(modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(String.format(Locale.ROOT, "%+.1f", value).replace("+0.0", "0").replace("-0.0", "0"), color = if (enabled) p.text else p.text2,
            fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.weight(1f).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
            BandSlider(value, enabled, onChange)
        }
        Text(label, color = if (highlight) p.red else p.text2, fontSize = 11.sp, maxLines = 1)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(text, color = if (on) Color.White else p.text, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) p.red else p.bg2)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp))
}
