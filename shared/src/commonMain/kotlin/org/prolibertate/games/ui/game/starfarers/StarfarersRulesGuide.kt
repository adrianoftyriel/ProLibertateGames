package org.prolibertate.games.ui.game.starfarers

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.starfarers.SF_WIN_POINTS
import org.prolibertate.games.game.starfarers.StarfarersOptions
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.LocalAppStrings
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.StringKey
import org.prolibertate.games.i18n.stringResource

/**
 * In-app tabbed Rules Reference for Starfarers of Katan (2019 revised edition).
 * Accessible both from Game Setup and from the in-game top bar.
 */
object StarfarersRulesGuide {

    enum class Topic(private val titleRes: StringKey) {
        OVERVIEW(Str.sf_topic_overview),
        TURN(Str.sf_topic_turn),
        RESOURCES(Str.sf_topic_resources),
        SHIPS(Str.sf_topic_ships),
        EXPLORE(Str.sf_topic_explore),
        ALIENS(Str.sf_topic_aliens),
        ENCOUNTERS(Str.sf_topic_encounters),
        TRADING(Str.sf_topic_trading),
        COSTS(Str.sf_topic_costs);

        val title: String get() = AppText.get(titleRes)
    }

    data class Section(
        val heading: String,
        val bullets: List<String>,
    )

    private fun t(id: StringKey, vararg args: Any): String = AppText.get(id, *args)

    private fun section(heading: StringKey, vararg bullets: StringKey): Section =
        Section(t(heading), bullets.map { t(it) })

    fun sectionsFor(topic: Topic, options: StarfarersOptions?): List<Section> = when (topic) {
        Topic.OVERVIEW -> listOf(
            Section(
                t(Str.sf_rg_overview_head),
                listOf(
                    t(Str.sf_rg_overview_1, options?.pointsToWin ?: SF_WIN_POINTS),
                    t(Str.sf_rg_overview_2),
                    t(Str.sf_rg_overview_3),
                    t(Str.sf_rg_overview_4),
                ),
            ),
        )
        Topic.TURN -> listOf(
            section(
                Str.sf_rg_turn_head,
                Str.sf_rg_turn_1,
                Str.sf_rg_turn_2,
                Str.sf_rg_turn_3,
            ),
        )
        Topic.RESOURCES -> listOf(
            section(
                Str.sf_rg_resources_head,
                Str.sf_rg_resources_1,
                Str.sf_rg_resources_2,
                Str.sf_rg_resources_3,
                Str.sf_rg_resources_4,
            ),
        )
        Topic.SHIPS -> listOf(
            section(
                Str.sf_rg_ships_head,
                Str.sf_rg_ships_1,
                Str.sf_rg_ships_2,
                Str.sf_rg_ships_3,
            ),
        )
        Topic.EXPLORE -> listOf(
            section(
                Str.sf_rg_explore_head,
                Str.sf_rg_explore_1,
                Str.sf_rg_explore_2,
                Str.sf_rg_explore_3,
                Str.sf_rg_explore_4,
            ),
        )
        Topic.ALIENS -> listOf(
            section(
                Str.sf_rg_aliens_head,
                Str.sf_rg_aliens_1,
                Str.sf_rg_aliens_2,
                Str.sf_rg_aliens_3,
                Str.sf_rg_aliens_4,
                Str.sf_rg_aliens_5,
            ),
        )
        Topic.ENCOUNTERS -> listOf(
            section(
                Str.sf_rg_encounters_head,
                Str.sf_rg_encounters_1,
                Str.sf_rg_encounters_2,
                Str.sf_rg_encounters_3,
            ),
        )
        Topic.TRADING -> listOf(
            section(
                Str.sf_rg_trading_head,
                Str.sf_rg_trading_1,
                Str.sf_rg_trading_2,
                Str.sf_rg_trading_3,
            ),
        )
        Topic.COSTS -> listOf(
            section(
                Str.sf_rg_costs_head,
                Str.sf_rg_costs_1,
                Str.sf_rg_costs_2,
                Str.sf_rg_costs_3,
                Str.sf_rg_costs_4,
                Str.sf_rg_costs_5,
            ),
        )
    }
}

/** Tabbed Rules Reference dialog usable from setup and during play. */
@Composable
fun StarfarersRulesDialog(
    activeOptions: StarfarersOptions?,
    onDismiss: () -> Unit,
) {
    var selectedTopic by remember { mutableStateOf(StarfarersRulesGuide.Topic.OVERVIEW) }
    val strings = LocalAppStrings.current
    val sections = remember(selectedTopic, activeOptions, strings) {
        StarfarersRulesGuide.sectionsFor(selectedTopic, activeOptions)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Str.sf_rg_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StarfarersRulesGuide.Topic.entries.forEach { topic ->
                        FilterChip(
                            selected = selectedTopic == topic,
                            onClick = { selectedTopic = topic },
                            label = { Text(topic.title) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    sections.forEachIndexed { idx, section ->
                        if (idx > 0) HorizontalDivider()
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = section.heading,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                section.bullets.forEach { bullet ->
                                    Text(
                                        text = "• $bullet",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Str.sf_btn_close)) }
        },
    )
}
