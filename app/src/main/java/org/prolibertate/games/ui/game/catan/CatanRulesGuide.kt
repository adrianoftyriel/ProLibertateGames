package org.prolibertate.games.ui.game.catan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
import androidx.annotation.StringRes
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.R
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.TbVariant
import org.prolibertate.games.i18n.AppText

/**
 * In-app Rules Reference for Katan and all Traders & Barbarians variants & scenarios.
 * Accessible both from [GameSetupScreen] and from the in-game top bar.
 */
object CatanRulesGuide {

    enum class Topic(@StringRes private val titleRes: Int) {
        ACTIVE(R.string.katanb_topic_active),
        BASE(R.string.katanb_topic_base),
        VARIANTS(R.string.katanb_topic_variants),
        SCENARIOS(R.string.katanb_topic_scenarios),
        QUICK_REF(R.string.katanb_topic_quickref);

        val title: String get() = AppText.get(titleRes)
    }

    data class Section(
        val heading: String,
        val bullets: List<String>,
    )

    private fun t(@StringRes id: Int, vararg args: Any): String = AppText.get(id, *args)

    /** A section whose heading and bullets are all resources. */
    private fun section(@StringRes heading: Int, vararg bullets: Int): Section =
        Section(t(heading), bullets.map { t(it) })

    fun sectionsFor(topic: Topic, options: CatanOptions?): List<Section> = when (topic) {
        Topic.ACTIVE -> activeSections(options)
        Topic.BASE -> baseSections()
        Topic.VARIANTS -> variantSections(null)
        Topic.SCENARIOS -> scenarioSections(null)
        Topic.QUICK_REF -> quickRefSections()
    }

    private fun activeSections(options: CatanOptions?): List<Section> {
        if (options == null || !options.tradersAndBarbarians) {
            return listOf(
                Section(
                    t(R.string.katanb_rg_active_base_head),
                    listOf(
                        t(R.string.katanb_rg_active_base_1, options?.pointsToWin ?: 10),
                        t(R.string.katanb_rg_active_base_2),
                        t(R.string.katanb_rg_active_base_3),
                    ),
                ),
            ) + baseSections()
        }

        val list = mutableListOf<Section>()
        list += Section(
            t(R.string.katanb_rg_overview_head),
            listOf(
                t(R.string.katanb_rg_overview_target, options.pointsToWin, options.playerCount),
                if (options.tbScenario == TbScenario.NONE) {
                    t(R.string.katanb_rg_overview_std)
                } else {
                    t(R.string.katanb_rg_overview_scenario, options.tbScenario.title)
                },
                t(
                    R.string.katanb_rg_overview_variants,
                    if (options.tbVariants.isEmpty()) {
                        t(R.string.katanb_rg_none)
                    } else {
                        options.tbVariants.joinToString(", ") { it.title }
                    },
                ),
            ),
        )
        if (options.tbScenario != TbScenario.NONE) {
            list += scenarioSections(options.tbScenario)
        }
        if (options.tbVariants.isNotEmpty()) {
            list += variantSections(options.tbVariants)
        }
        return list
    }

    private fun baseSections(): List<Section> = listOf(
        section(
            R.string.katanb_rg_turn_head,
            R.string.katanb_rg_turn_1,
            R.string.katanb_rg_turn_2,
            R.string.katanb_rg_turn_3,
        ),
        section(R.string.katanb_rg_win_head, R.string.katanb_rg_win_1, R.string.katanb_rg_win_2),
    )

    private fun variantSections(only: Set<TbVariant>?): List<Section> {
        val all = mapOf(
            TbVariant.FRIENDLY_ROBBER to section(
                R.string.katanb_rg_fr_head,
                R.string.katanb_rg_fr_1,
                R.string.katanb_rg_fr_2,
                R.string.katanb_rg_fr_3,
            ),
            TbVariant.EVENT_CARDS to section(
                R.string.katanb_rg_ev_head,
                R.string.katanb_rg_ev_1,
                R.string.katanb_rg_ev_2,
                R.string.katanb_rg_ev_3,
            ),
            TbVariant.HARBORMASTER to section(
                R.string.katanb_rg_hm_head,
                R.string.katanb_rg_hm_1,
                R.string.katanb_rg_hm_2,
                R.string.katanb_rg_hm_3,
            ),
            TbVariant.TWO_PLAYER to section(
                R.string.katanb_rg_k2_head,
                R.string.katanb_rg_k2_1,
                R.string.katanb_rg_k2_2,
                R.string.katanb_rg_k2_3,
                R.string.katanb_rg_k2_4,
                R.string.katanb_rg_k2_5,
            ),
        )
        val keys = only ?: TbVariant.entries.toSet()
        return TbVariant.entries.filter { it in keys }.map { all.getValue(it) }
    }

    private fun scenarioSections(only: TbScenario?): List<Section> {
        val all = mapOf(
            TbScenario.FISHERMEN to section(
                R.string.katanb_rg_s1_head,
                R.string.katanb_rg_s1_1,
                R.string.katanb_rg_s1_2,
                R.string.katanb_rg_s1_3,
                R.string.katanb_rg_s1_4,
            ),
            TbScenario.RIVERS to section(
                R.string.katanb_rg_s2_head,
                R.string.katanb_rg_s2_1,
                R.string.katanb_rg_s2_2,
                R.string.katanb_rg_s2_3,
                R.string.katanb_rg_s2_4,
                R.string.katanb_rg_s2_5,
            ),
            TbScenario.CARAVANS to section(
                R.string.katanb_rg_s3_head,
                R.string.katanb_rg_s3_1,
                R.string.katanb_rg_s3_2,
                R.string.katanb_rg_s3_3,
                R.string.katanb_rg_s3_4,
            ),
            TbScenario.BARBARIAN_ATTACK to section(
                R.string.katanb_rg_s4_head,
                R.string.katanb_rg_s4_1,
                R.string.katanb_rg_s4_2,
                R.string.katanb_rg_s4_3,
                R.string.katanb_rg_s4_4,
            ),
            TbScenario.TRADERS_AND_BARBARIANS to section(
                R.string.katanb_rg_s5_head,
                R.string.katanb_rg_s5_1,
                R.string.katanb_rg_s5_2,
                R.string.katanb_rg_s5_3,
                R.string.katanb_rg_s5_4,
            ),
        )
        return if (only != null) listOfNotNull(all[only]) else TbScenario.entries.mapNotNull { all[it] }
    }

    private fun quickRefSections(): List<Section> = listOf(
        section(
            R.string.katanb_rg_q_cost_head,
            R.string.katanb_rg_q_cost_1,
            R.string.katanb_rg_q_cost_2,
            R.string.katanb_rg_q_cost_3,
            R.string.katanb_rg_q_cost_4,
            R.string.katanb_rg_q_cost_5,
            R.string.katanb_rg_q_cost_6,
            R.string.katanb_rg_q_cost_7,
        ),
        section(
            R.string.katanb_rg_q_fish_head,
            R.string.katanb_rg_q_fish_1,
            R.string.katanb_rg_q_fish_2,
            R.string.katanb_rg_q_fish_3,
            R.string.katanb_rg_q_fish_4,
            R.string.katanb_rg_q_fish_5,
        ),
        section(
            R.string.katanb_rg_q_vp_head,
            R.string.katanb_rg_q_vp_1,
            R.string.katanb_rg_q_vp_2,
            R.string.katanb_rg_q_vp_3,
        ),
    )
}

/** Tabbed Rules Reference dialog usable from setup and during play. */
@Composable
fun CatanRulesDialog(
    activeOptions: CatanOptions?,
    onDismiss: () -> Unit,
) {
    var selectedTopic by remember(activeOptions) {
        mutableStateOf(
            if (activeOptions != null) CatanRulesGuide.Topic.ACTIVE else CatanRulesGuide.Topic.BASE,
        )
    }
    val language = LocalContext.current
    val sections = remember(selectedTopic, activeOptions, language) {
        CatanRulesGuide.sectionsFor(selectedTopic, activeOptions)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.katanb_rg_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CatanRulesGuide.Topic.entries.forEach { topic ->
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
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.katanb_close)) }
        },
    )
}
