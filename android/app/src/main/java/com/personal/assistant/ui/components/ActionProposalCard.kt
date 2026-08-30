package com.personal.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.assistant.domain.model.ActionProposal
import com.personal.assistant.domain.model.ActionStatus
import com.personal.assistant.ui.theme.*

@Composable
fun ActionProposalCard(
    proposal: ActionProposal,
    onConfirm: (ActionProposal) -> Unit,
    onEdit: (ActionProposal) -> Unit,
    onCancel: (ActionProposal) -> Unit,
    modifier: Modifier = Modifier
) {
    HudCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        borderColor = StatusAmber
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ACTION REQUIRED",
                    style = MaterialTheme.typography.titleMedium,
                    color = StatusAmber,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = proposal.status.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanPrimary,
                    modifier = Modifier
                        .background(CyanSubtle, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            HorizontalDivider(
                modifier = Modifier.fillMaxWidth(),
                thickness = 1.dp,
                color = StatusAmber.copy(alpha = 0.3f)
            )

            Text(
                text = proposal.title,
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )

            Text(
                text = proposal.summary,
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary
            )

            // Explicit side-effect preview fields
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(HudCardFill)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(text = "• Target / Account: ${proposal.accountOrTarget}", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                if (proposal.sideEffects.isNotEmpty()) {
                    Text(text = "• Side Effects: ${proposal.sideEffects.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                proposal.payload.forEach { (key, value) ->
                    Text(text = "• $key: $value", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }

            if (proposal.status == ActionStatus.PROPOSED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onConfirm(proposal) },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusGreen, contentColor = HudBackground),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Confirm")
                    }

                    OutlinedButton(
                        onClick = { onEdit(proposal) },
                        border = androidx.compose.foundation.BorderStroke(1.dp, CyanPrimary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit")
                    }

                    Button(
                        onClick = { onCancel(proposal) },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusRed, contentColor = TextPrimary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Cancel")
                    }
                }
            } else if (proposal.resultSummary != null) {
                Text(
                    text = "Result: ${proposal.resultSummary}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusGreen
                )
            }
        }
    }
}
