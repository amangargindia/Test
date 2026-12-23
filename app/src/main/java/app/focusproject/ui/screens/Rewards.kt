package app.focusproject.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.focusproject.data.Repository
import app.focusproject.data.RewardTarget
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.life.FormDialog
import app.focusproject.ui.life.Naming

/** What a reward can be set on. */
data class RewardSpot(val type: String, val id: String, val name: String)

fun rewardTargetLabel(type: String) = when (type) {
    RewardTarget.TASK -> "task"; RewardTarget.HABIT -> "habit"; RewardTarget.PHASE -> "phase"; else -> "project"
}

/** Sets or removes the reward for finishing a task, habit, phase or project. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RewardDialog(vm: AppViewModel, spot: RewardSpot, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf<String?>(null) }; var original by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(spot) { if (text == null) { original = vm.repo.dao.rewardFor(spot.type, spot.id)?.text ?: ""; text = original } }
    val t = text ?: return
    val finishing = if (spot.type == RewardTarget.HABIT || spot.type == RewardTarget.PHASE) "every task in ${spot.name}" else spot.name
    FormDialog("Reward", icon = Icons.Outlined.EmojiEvents, onDismiss = onDismiss, onSave = { vm.run { vm.repo.setReward(spot.type, spot.id, t) }; onDismiss() },
        extra = if (original.isBlank()) null else ({ app.focusproject.ui.DeleteText("this reward", original, label = "Remove") { vm.run { vm.repo.setReward(spot.type, spot.id, "") }; onDismiss() } })) {
        Text("When you finish $finishing, the app tells you that you have earned it.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Naming(t, { text = it }, "What will it be?")
        if (t.isBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("A film tonight", "Something sweet", "A long walk", "An hour of games", "A new book", "A day off").forEach { SuggestionChip(onClick = { text = it }, label = { Text(it) }) } }
    }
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
