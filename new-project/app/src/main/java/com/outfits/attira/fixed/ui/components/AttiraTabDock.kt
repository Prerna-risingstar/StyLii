package com.outfits.attira.fixed.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.model.AttiraTab
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette

/**
 * Bottom Navigation Dock matching Attira Dev (`WARDROBE | STYLIST | [Center] | SAVED | PROFILE`).
 *
 * Uses Compose's lifecycle-aware `animateColorAsState`, dark outlined center action circle
 * (`+` on Wardrobe, Hanger on Stylist, Chat on Saved/Profile), and 3-dash active stitch indicator.
 */
@Composable
fun AttiraTabDock(
    selectedTab: AttiraTab,
    onSelectTab: (AttiraTab) -> Unit,
    onCenterAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.dockBackground.copy(alpha = 0.96f))
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.border)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            TabDockItem(
                label = AttiraTab.WARDROBE.label,
                selected = selectedTab == AttiraTab.WARDROBE,
                onClick = { onSelectTab(AttiraTab.WARDROBE) },
                modifier = Modifier.weight(1f)
            )
            TabDockItem(
                label = AttiraTab.STYLIST.label,
                selected = selectedTab == AttiraTab.STYLIST,
                onClick = { onSelectTab(AttiraTab.STYLIST) },
                modifier = Modifier.weight(1f)
            )

            // Center outlined action button adapts per active tab just like Attira Dev
            val centerIcon = when (selectedTab) {
                AttiraTab.STYLIST -> Icons.Default.Checkroom
                AttiraTab.WARDROBE -> Icons.Default.Add
                AttiraTab.SAVED, AttiraTab.PROFILE -> Icons.Default.ChatBubbleOutline
            }

            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceElevated)
                    .border(1.5.dp, palette.inkMuted.copy(alpha = 0.65f), CircleShape)
                    .clickable(onClick = onCenterAction),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = centerIcon,
                    contentDescription = "Center action",
                    tint = palette.ink,
                    modifier = Modifier.size(22.dp)
                )
            }

            TabDockItem(
                label = AttiraTab.SAVED.label,
                selected = selectedTab == AttiraTab.SAVED,
                onClick = { onSelectTab(AttiraTab.SAVED) },
                modifier = Modifier.weight(1f)
            )
            TabDockItem(
                label = AttiraTab.PROFILE.label,
                selected = selectedTab == AttiraTab.PROFILE,
                onClick = { onSelectTab(AttiraTab.PROFILE) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TabDockItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current
    val textColor by animateColorAsState(
        targetValue = if (selected) palette.ink else palette.inkMuted,
        label = "tabColor"
    )

    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            style = AttiraTypography.MicroLabel.copy(
                fontSize = 10.sp,
                letterSpacing = 1.2.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = textColor,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(6.dp))
        // 3-dash stitch indicator (`stitch`) matching Attira Dev
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .width(7.dp)
                        .height(2.dp)
                        .background(
                            if (selected) palette.ink else palette.dockBackground.copy(alpha = 0f)
                        )
                )
            }
        }
    }
}
