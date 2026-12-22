package app.focusproject.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.focusproject.data.Repository
import app.focusproject.data.RewardTarget
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap

/** What a reward can be set on. */
data class RewardSpot(val type: String, val id: String, val name: String)

fun rewardTargetLabel(type: String) = when (type) {
    RewardTarget.TASK -> "task"; RewardTarget.HABIT -> "habit"; RewardTarget.PHASE -> "phase"; else -> "project"
}

/** Sets or removes the reward for finishing a task, habit, phase or project. */
@Composable
fun RewardDialog(vm: AppViewModel, spot: RewardSpot, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf<String?>(null) }
    var original by remember { mutableStateOf("") }
    LaunchedEffect(spot) { original = vm.repo.dao.rewardFor(spot.type, spot.id)?.text ?: ""; text = original }
    val t = text ?: return
    val finishing = when (spot.type) {
        RewardTarget.HABIT, RewardTarget.PHASE -> "every task in ${spot.name}"
        else -> spot.name
    }
    var removing by remember { mutableStateOf(false) }
    if (removing) app.focusproject.ui.ConfirmDelete("this reward", original, onDismiss = { removing = false }) { vm.run { vm.repo.setReward(spot.type, spot.id, "") }; onDismiss() }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.EmojiEvents, null) },
        title = { Text("Reward") },
        text = {
            Column {
                Text("When you finish $finishing, the app tells you you've earned it.", style = MaterialTheme.typography.bodyMedium)
                Gap()
                OutlinedTextField(t, { text = it }, label = { Text("For example: a movie night") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { vm.run { vm.repo.setReward(spot.type, spot.id, t) }; onDismiss() }) { Text("Save") } },
        dismissButton = {
            if (original.isNotBlank()) TextButton(onClick = { removing = true }) { Text("Remove") }
            else TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** Shown when a reward is earned. */
@Composable
fun RewardEarnedDialog(vm: AppViewModel, e: Repository.EarnedReward, onDismiss: () -> Unit) {
    LaunchedEffect(e.reward.id) { vm.app.speaker.say("Well done. You finished ${e.what}. You've earned your reward: ${e.reward.text}", force = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.EmojiEvents, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Reward earned", textAlign = TextAlign.Center) },
        text = {
            Column {
                Text("You finished ${e.what}.", style = MaterialTheme.typography.bodyLarge)
                Gap()
                Text(e.reward.text, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = { TextButton(onClick = { vm.run { vm.repo.claimReward(e.reward.id) }; onDismiss() }) { Text("Taking it now") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Later") } },
    )
}
