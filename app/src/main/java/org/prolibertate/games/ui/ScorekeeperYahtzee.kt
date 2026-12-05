package org.prolibertate.games.ui

import org.prolibertate.games.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.yahtzee.UPPER_BONUS
import org.prolibertate.games.game.yahtzee.UPPER_BONUS_AT
import org.prolibertate.games.game.yahtzee.YAHTZEE_BONUS
import org.prolibertate.games.game.yahtzee.YahtzeeCategory
import org.prolibertate.games.score.ScorePlayer
import org.prolibertate.games.score.ScoreSheet
import org.prolibertate.games.score.SetYahtzeeBonuses
import org.prolibertate.games.score.SetYahtzeeBox
import org.prolibertate.games.score.SheetOp
import org.prolibertate.games.score.RemovePlayer
import org.prolibertate.games.score.RenamePlayer

private val LABEL_WIDTH = 124.dp
private val CELL_WIDTH = 80.dp
private val ROW_HEIGHT = 44.dp

@Composable
private fun categoryLabel(category: YahtzeeCategory): String = stringResource(
    when (category) {
        YahtzeeCategory.ONES -> R.string.score_yz_ones
        YahtzeeCategory.TWOS -> R.string.score_yz_twos
        YahtzeeCategory.THREES -> R.string.score_yz_threes
        YahtzeeCategory.FOURS -> R.string.score_yz_fours
        YahtzeeCategory.FIVES -> R.string.score_yz_fives
        YahtzeeCategory.SIXES -> R.string.score_yz_sixes
        YahtzeeCategory.THREE_OF_A_KIND -> R.string.score_yz_three_kind
        YahtzeeCategory.FOUR_OF_A_KIND -> R.string.score_yz_four_kind
        YahtzeeCategory.FULL_HOUSE -> R.string.score_yz_full_house
        YahtzeeCategory.SMALL_STRAIGHT -> R.string.score_yz_small_straight
        YahtzeeCategory.LARGE_STRAIGHT -> R.string.score_yz_large_straight
        YahtzeeCategory.YAHTZEE -> R.string.score_yz_yahtzee
        YahtzeeCategory.CHANCE -> R.string.score_yz_chance
    }
)

/** What a box can be worth, for the ones that only take a few values. */
private fun fixedChoices(category: YahtzeeCategory): List<Int>? = when (category) {
    YahtzeeCategory.FULL_HOUSE -> listOf(0, 25)
    YahtzeeCategory.SMALL_STRAIGHT -> listOf(0, 30)
    YahtzeeCategory.LARGE_STRAIGHT -> listOf(0, 40)
    YahtzeeCategory.YAHTZEE -> listOf(0, 50)
    YahtzeeCategory.THREE_OF_A_KIND, YahtzeeCategory.FOUR_OF_A_KIND, YahtzeeCategory.CHANCE -> null
    else -> category.face!!.let { face -> (0..5).map { it * face } }
}

private sealed interface Editing {
    data class Box(val player: ScorePlayer, val category: YahtzeeCategory) : Editing
    data class Bonuses(val player: ScorePlayer) : Editing
}

/**
 * A card per player side by side: a row per box, with the upper-section bonus
 * and the totals worked out underneath. Tap a box to write a score in.
 */
@Composable
internal fun YahtzeeScoreSheet(
    modifier: Modifier,
    sheet: ScoreSheet,
    onOp: (SheetOp) -> Unit,
    recentNames: List<String>,
    onNameUsed: (String) -> Unit,
) {
    val across = rememberScrollState()
    var editing by remember { mutableStateOf<Editing?>(null) }
    var renaming by remember { mutableStateOf(-1) }
    val totals = sheet.players.map { sheet.total(it.id) }
    val best = totals.maxOrNull() ?: 0
    val anyScored = sheet.cards.values.any { card -> card.boxes.any { it != null } }

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.score_yz_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            YRow(sheet, across, label = "", header = true) { player ->
                Cell(sheet.displayName(player), bold = true) { renaming = player.id }
            }

            YahtzeeCategory.entries.forEach { category ->
                YRow(sheet, across, label = categoryLabel(category)) { player ->
                    val value = sheet.card(player.id)[category]
                    Cell(value?.toString() ?: "") { editing = Editing.Box(player, category) }
                }
                if (category == YahtzeeCategory.SIXES) {
                    YRow(sheet, across, label = stringResource(R.string.score_yz_upper_bonus), muted = true) { player ->
                        val card = sheet.card(player.id)
                        Cell(
                            text = if (card.upperBonus > 0) "+$UPPER_BONUS" else "${card.upperSubtotal}/$UPPER_BONUS_AT",
                            muted = true,
                        ) {}
                    }
                }
            }
            YRow(sheet, across, label = stringResource(R.string.score_yz_bonus)) { player ->
                val count = sheet.card(player.id).bonuses
                Cell(if (count > 0) "+${count * YAHTZEE_BONUS}" else "") { editing = Editing.Bonuses(player) }
            }
            YRow(sheet, across, label = stringResource(R.string.score_yz_total), header = true) { player ->
                val total = sheet.total(player.id)
                Cell(total.toString(), bold = true, highlight = anyScored && total == best) {}
            }
        }
    }

    when (val e = editing) {
        is Editing.Box -> BoxDialog(
            title = "${sheet.displayName(e.player)} · ${categoryLabel(e.category)}",
            category = e.category,
            current = sheet.card(e.player.id)[e.category],
            onSet = { onOp(SetYahtzeeBox(e.player.id, e.category, it)); editing = null },
            onDismiss = { editing = null },
        )

        is Editing.Bonuses -> AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.score_yz_extra_title, sheet.displayName(e.player))) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.score_yz_extra_body, YAHTZEE_BONUS),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    ChipRow(
                        values = (0..4).toList(),
                        selected = sheet.card(e.player.id).bonuses,
                        label = { it.toString() },
                        onPick = { onOp(SetYahtzeeBonuses(e.player.id, it)); editing = null },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.score_yz_close)) } },
        )

        null -> Unit
    }

    sheet.players.firstOrNull { it.id == renaming }?.let { player ->
        RenameDialog(
            sheet = sheet,
            player = player,
            recentNames = recentNames,
            onNameUsed = onNameUsed,
            onName = { onOp(RenamePlayer(player.id, it)) },
            onRemove = { onOp(RemovePlayer(player.id)); renaming = -1 },
            onDismiss = { renaming = -1 },
        )
    }
}

/** Builds one row: its label, then [cell] for each player, scrolling together. */
@Composable
private fun YRow(
    sheet: ScoreSheet,
    scroll: ScrollState,
    label: String,
    header: Boolean = false,
    muted: Boolean = false,
    cell: @Composable (ScorePlayer) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .background(if (header) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(LABEL_WIDTH).padding(horizontal = 8.dp),
        )
        Row(modifier = Modifier.horizontalScroll(scroll)) {
            sheet.players.forEach { player -> cell(player) }
        }
    }
}

@Composable
private fun Cell(
    text: String,
    bold: Boolean = false,
    muted: Boolean = false,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(CELL_WIDTH)
            .height(ROW_HEIGHT)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            .then(if (highlight) Modifier.background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(
    values: List<Int>,
    selected: Int?,
    label: (Int) -> String,
    onPick: (Int) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        values.forEach { value ->
            FilterChip(
                selected = value == selected,
                onClick = { onPick(value) },
                label = { Text(label(value)) },
            )
        }
    }
}

@Composable
private fun BoxDialog(
    title: String,
    category: YahtzeeCategory,
    current: Int?,
    onSet: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val choices = fixedChoices(category)
    var typed by remember { mutableStateOf(current?.toString().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            if (choices != null) {
                ChipRow(values = choices, selected = current, label = { it.toString() }, onPick = { onSet(it) })
            } else {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.filter(Char::isDigit).take(2) },
                    label = { Text(stringResource(R.string.score_yz_dice_total)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            if (choices == null) {
                TextButton(
                    enabled = typed.toIntOrNull() != null,
                    onClick = { onSet(typed.toInt()) },
                ) { Text(stringResource(R.string.score_yz_set)) }
            }
        },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onSet(null) }) { Text(stringResource(R.string.score_yz_clear)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.score_cancel)) }
            }
        },
    )
}
