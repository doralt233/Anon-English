package com.anonenglish.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.data.local.MistakeReason
import com.anonenglish.app.ui.components.withFeedback
import com.anonenglish.app.ui.theme.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MistakeReasonPicker(
    selected: MistakeReason?,
    suggested: MistakeReason? = null,
    title: String = "记录错因（可选，点击可修改，不选即跳过）",
    onSelect: (MistakeReason) -> Unit
) {
    val ordered = if (suggested != null) {
        listOf(suggested) + MistakeReason.entries.filter { it != suggested }
    } else MistakeReason.entries

    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = Muted, fontSize = 12.sp)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            ordered.forEach { reason ->
                val isSelected = selected == reason
                FilterChip(
                    selected = isSelected,
                    onClick = withFeedback { onSelect(reason) },
                    border = null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SoftAccent,
                        selectedLabelColor = AccentColor,
                        containerColor = Track,
                        labelColor = Muted
                    ),
                    modifier = Modifier.testTag("reasonChip_${reason.name}"),
                    label = {
                        Text(
                            reason.label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                )
            }
        }
    }
}
