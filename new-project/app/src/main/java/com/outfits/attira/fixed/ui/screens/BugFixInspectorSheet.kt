package com.outfits.attira.fixed.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.model.AttiraSampleData
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette

/**
 * Interactive Bug-Fix Inspector Sheet for live invigilator walkthroughs.
 * Allows toggling between Fixed mode (default) and Buggy mode to compare before/after live.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BugFixInspectorSheet(
    fixesEnabled: Boolean,
    onToggleFixes: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAttiraPalette.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        contentColor = palette.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "WHAT WE FIXED",
                        style = AttiraTypography.MicroLabel,
                        color = palette.accent
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (fixesEnabled) "All 8 Fixes On (Smooth Mode)" else "Showing Old Attira Dev Bugs",
                        style = AttiraTypography.CardTitle,
                        color = palette.ink
                    )
                }
                Switch(
                    checked = fixesEnabled,
                    onCheckedChange = onToggleFixes,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.ink,
                        checkedTrackColor = palette.success
                    )
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
            ) {
                items(AttiraSampleData.bugFixes) { fix ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceElevated)
                            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "FIX #${fix.id} · ${fix.screen}",
                                style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                                color = if (fixesEnabled) palette.success else palette.accent
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = fix.title,
                            style = AttiraTypography.Body.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.ink
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Problem: ${fix.rootCause}",
                            style = AttiraTypography.Body.copy(fontSize = 13.sp),
                            color = palette.inkMuted
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Fixed: ${fix.fixApplied}",
                            style = AttiraTypography.Body.copy(fontSize = 13.sp),
                            color = palette.ink
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
