package org.prolibertate.games.score

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.prolibertate.games.game.yahtzee.YahtzeeCategory
import org.prolibertate.games.net.NetMessage
import org.prolibertate.games.net.SheetEdit
import org.prolibertate.games.net.protocolJson

class YahtzeeSheetTest {

    private val table = ScoreSheet.of(2, ScoringMode.YAHTZEE)
    private val a = table.players[0].id
    private val b = table.players[1].id

    @Test
    fun `upper bonus applies at 63 and not before`() {
        val face = listOf(
            YahtzeeCategory.ONES to 3, YahtzeeCategory.TWOS to 6, YahtzeeCategory.THREES to 9,
            YahtzeeCategory.FOURS to 12, YahtzeeCategory.FIVES to 15, YahtzeeCategory.SIXES to 18,
        )
        var sheet = table
        face.dropLast(1).forEach { (c, p) -> sheet = SetYahtzeeBox(a, c, p).applyTo(sheet) }
        assertEquals(45, sheet.total(a))
        sheet = SetYahtzeeBox(a, YahtzeeCategory.SIXES, 18).applyTo(sheet)
        assertEquals(63 + 35, sheet.total(a))
        assertEquals(0, sheet.total(b))
    }

    @Test
    fun `extra yahtzees add a hundred each and clearing a box takes it back`() {
        var sheet = SetYahtzeeBox(a, YahtzeeCategory.YAHTZEE, 50).applyTo(table)
        sheet = SetYahtzeeBonuses(a, 2).applyTo(sheet)
        assertEquals(250, sheet.total(a))
        sheet = SetYahtzeeBox(a, YahtzeeCategory.YAHTZEE, null).applyTo(sheet)
        assertEquals(200, sheet.total(a))
        assertNull(sheet.card(a)[YahtzeeCategory.YAHTZEE])
    }

    @Test
    fun `removing a player drops their card and unknown players are ignored`() {
        val sheet = SetYahtzeeBox(b, YahtzeeCategory.CHANCE, 20).applyTo(ScoreSheet.of(3, ScoringMode.YAHTZEE))
        val three = sheet.players[2].id
        assertEquals(sheet, SetYahtzeeBox(999, YahtzeeCategory.CHANCE, 5).applyTo(sheet))
        assertEquals(setOf(b), sheet.withPlayerRemoved(three).cards.keys)
        assertEquals(emptySet<Int>(), sheet.withPlayerRemoved(b).cards.keys)
    }

    @Test
    fun `a yahtzee sheet survives the wire`() {
        val sheet = SetYahtzeeBox(a, YahtzeeCategory.FULL_HOUSE, 25).applyTo(table)
        val edit: NetMessage = SheetEdit(1, SetYahtzeeBox(a, YahtzeeCategory.FULL_HOUSE, null))
        assertEquals(edit, protocolJson.decodeFromString<NetMessage>(protocolJson.encodeToString(edit)))
        assertEquals(sheet, protocolJson.decodeFromString<ScoreSheet>(protocolJson.encodeToString(sheet)))
    }
}
