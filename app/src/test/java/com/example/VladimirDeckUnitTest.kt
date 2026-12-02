package com.example

import com.example.engine.CombatEngine
import com.example.engine.CombatPhase
import com.example.engine.CombatResolutionEngine
import com.example.engine.CombatSimulator
import com.example.engine.CombatState
import com.example.engine.OracleEyeSimulator
import com.example.engine.PriorityHolder
import com.example.engine.RoundEngine
import com.example.model.CardCatalog
import com.example.model.CardType
import com.example.model.Keyword
import com.example.model.Region
import com.example.model.SpellSpeed
import com.example.model.UnitOnBoard
import com.example.ui.components.cardPortraitRes
import com.example.ui.components.championPortraitRes
import com.example.ui.components.isFullFrameCardArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VladimirDeckUnitTest {

    private fun vladState(
        starLevel: Int = 0,
        playerMana: Int = 10,
        playerMaxMana: Int = 10,
        playerSpellMana: Int = 3,
        playerNexusHp: Int = 30,
        playerMaxHp: Int = 30,
        enemyNexusHp: Int = 30,
        enemyMaxHp: Int = 30,
        playerBoard: List<UnitOnBoard> = emptyList(),
        enemyBoard: List<UnitOnBoard> = emptyList(),
        playerHasAttackToken: Boolean = true
    ): CombatState {
        return testBaseState(
            playerMana = playerMana,
            playerBoard = playerBoard,
            enemyBoard = enemyBoard,
            playerHasAttackToken = playerHasAttackToken
        ).copy(
            championId = "champ_vladimir",
            starLevel = starLevel,
            playerMaxMana = playerMaxMana,
            playerSpellMana = playerSpellMana,
            playerNexusHp = playerNexusHp,
            playerMaxHp = playerMaxHp,
            enemyNexusHp = enemyNexusHp,
            enemyMaxHp = enemyMaxHp
        )
    }

    @Test
    fun `vladimir catalog baseDeck 9 cards 18 copies portraits and no unrequested lv20 items`() {
        val champ = CardCatalog.getChampion("champ_vladimir")
        assertEquals("Vladimir", champ.name)
        assertEquals(Region.NOXUS, champ.region)
        assertEquals(9, champ.baseDeck.size)
        assertEquals(18, champ.baseDeck.sumOf { it.copies })
        assertTrue(champ.baseDeck.all { it.copies == 2 })

        val expectedIds = listOf(
            "card_vladimir",
            "card_nhen_cung",
            "card_huyet_hau",
            "card_huyet_do",
            "card_no_mau_tra_mau",
            "card_huyet_giam",
            "card_ke_du_cuoc_vui",
            "card_quan_doan_thiet_giap",
            "card_huyet_minh"
        )
        assertEquals(expectedIds, champ.baseDeck.map { it.cardId })

        val lv30Deck = CardCatalog.applyLevelDeckItems("champ_vladimir", champ.baseDeck, 30)
        assertEquals(champ.baseDeck, lv30Deck)

        val relatedSkillIds = listOf(
            "skill_vladimir_play",
            "skill_vladimir_attack",
            "skill_quan_doan_thiet_giap",
            "card_huyet_thuat",
            "card_thuong_vu_huyet_sac",
            "card_ho_mau",
            "card_thuy_trieu_mau"
        )
        (expectedIds + relatedSkillIds).forEach { id ->
            val card = CardCatalog.findCardOrNull(id)
            assertNotNull("Expected card $id in CardCatalog", card)
            assertNotNull("Expected portrait for $id", cardPortraitRes(id))
            assertTrue("Expected full-frame art for $id", isFullFrameCardArt(id))
        }

        val vladCard = CardCatalog.getCard("card_vladimir")
        assertEquals(5, vladCard.cost)
        assertEquals(5, vladCard.basePower)
        assertEquals(5, vladCard.baseHealth)
        assertTrue(vladCard.keywords.contains(Keyword.FEARSOME))

        val lv1Res = championPortraitRes("card_vladimir", isLeveledUp = false)
        val lv2Res = championPortraitRes("card_vladimir", isLeveledUp = true)
        assertNotNull(lv1Res)
        assertNotNull(lv2Res)
        assertNotEquals(lv1Res, lv2Res)
    }

    @Test
    fun `vladimir play skill deals 1 to chosen allies and equal total damage to 1 enemy and plays cleanly without enemy`() {
        val ally1 = UnitOnBoard("a1", CardCatalog.getCard("card_huyet_do"), true, 2, 3, 3, emptySet())
        val ally2 = UnitOnBoard("a2", CardCatalog.getCard("card_huyet_giam"), true, 3, 3, 3, emptySet())
        val enemy = UnitOnBoard("e1", CardCatalog.getCard("card_badgerbear"), false, 4, 4, 4, emptySet())
        val vladHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_vladimir"))

        val state = vladState(
            playerMana = 5,
            playerBoard = listOf(ally1, ally2),
            enemyBoard = listOf(enemy)
        ).copy(playerHand = listOf(vladHand))

        val afterPlay = CombatEngine.playCardFromHand(state, vladHand.instanceId, targetUnitId = "a1,a2|e1")
        assertTrue(afterPlay.playerBoard.any { it.template.id == "card_vladimir" })
        assertEquals(1, afterPlay.spellStack.size)
        assertEquals("skill_vladimir_play", afterPlay.spellStack.first().card.id)
        assertEquals(PriorityHolder.ENEMY, afterPlay.priorityHolder)

        val resolved = CombatEngine.resolveSpellStack(afterPlay)
        assertEquals(2, resolved.playerBoard.find { it.instanceId == "a1" }?.health)
        assertEquals(2, resolved.playerBoard.find { it.instanceId == "a2" }?.health)
        assertEquals(2, resolved.enemyBoard.find { it.instanceId == "e1" }?.health)
        // Ally1 (Huyết Đồ) survived 1 damage -> enemy Nexus took 1 damage
        assertEquals(29, resolved.enemyNexusHp)
        // Ally2 (Huyết Giám) survived 1 damage -> created 1 Crimson card in hand
        assertEquals(1, resolved.playerHand.size)

        // Playing Vladimir with no enemies on board summons him directly without queueing skill
        val vladNoEnemy = RoundEngine.createHandInstance(CardCatalog.getCard("card_vladimir"))
        val emptyEnemyState = vladState(playerMana = 5, playerBoard = listOf(ally1)).copy(playerHand = listOf(vladNoEnemy))
        val afterEmptyEnemyPlay = CombatEngine.playCardFromHand(emptyEnemyState, vladNoEnemy.instanceId, targetUnitId = null)
        assertTrue(afterEmptyEnemyPlay.playerBoard.any { it.template.id == "card_vladimir" })
        assertTrue(afterEmptyEnemyPlay.spellStack.isEmpty())
    }

    @Test
    fun `vladimir levels up after 5 allies survive damage and Lv2 attack skill hits only right allies`() {
        val toughAllyLeft = UnitOnBoard("left1", CardCatalog.getCard("card_tough_poro"), false, 1, 1, 1, setOf(Keyword.TOUGH))
        val vladUnit = UnitOnBoard("vlad1", CardCatalog.getCard("card_vladimir"), false, 5, 5, 5, setOf(Keyword.FEARSOME))
        val rightAlly1 = UnitOnBoard("right1", CardCatalog.getCard("card_huyet_do"), true, 2, 3, 3, emptySet())
        val rightAlly2 = UnitOnBoard("right2", CardCatalog.getCard("card_huyet_minh"), true, 5, 5, 5, emptySet())

        val minhHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_huyet_minh"))
        val noMauHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_no_mau_tra_mau"))
        var s = vladState(
            playerBoard = listOf(toughAllyLeft, vladUnit, rightAlly1, rightAlly2),
            enemyNexusHp = 30,
            playerNexusHp = 25
        ).copy(playerHand = listOf(minhHand, noMauHand))
        // Huyết Minh damages all 4 other allies: toughAllyLeft (Tough -> 0 dmg, does not count) + vlad1 + right1 + right2 = 3 survive damage!
        s = CombatEngine.playCardFromHand(s, minhHand.instanceId)
        assertEquals(3, s.playerAlliesSurvivedDamageCount)
        assertFalse(s.leveledUpPlayerChampionIds.contains("card_vladimir"))

        // 4th survive via Nợ Máu Trả Máu on rightAlly2 (4 -> 3) -> still 4 (< 5)
        s = CombatEngine.playCardFromHand(
            s.copy(priorityHolder = PriorityHolder.PLAYER),
            noMauHand.instanceId,
            targetUnitId = "right2"
        )
        assertEquals(4, s.playerAlliesSurvivedDamageCount)
        assertFalse(s.leveledUpPlayerChampionIds.contains("card_vladimir"))

        // 5th survive via Nợ Máu Trả Máu on rightAlly2 (3 -> 2) -> reaches 5 -> Vladimir levels up!
        val noMauHand2 = RoundEngine.createHandInstance(CardCatalog.getCard("card_no_mau_tra_mau"))
        s = s.copy(playerHand = s.playerHand + noMauHand2, priorityHolder = PriorityHolder.PLAYER)
        s = CombatEngine.playCardFromHand(s, noMauHand2.instanceId, targetUnitId = "right2")

        assertTrue(s.playerAlliesSurvivedDamageCount >= 5)
        assertTrue(s.leveledUpPlayerChampionIds.contains("card_vladimir"))
        val lv2Vlad = s.playerBoard.first { it.instanceId == "vlad1" }
        assertTrue(lv2Vlad.isLeveledUp)
        assertEquals(6, lv2Vlad.power)
        assertEquals(6, lv2Vlad.maxHealth)
        assertTrue(lv2Vlad.keywords.contains(Keyword.REGENERATION))

        // Enter attack phase and declare attackers: left1, vlad1, right1, right2
        s = CombatEngine.enterAttackDeclaration(s).copy(
            attackingUnitIds = listOf("left1", "vlad1", "right1", "right2")
        )
        val committed = CombatEngine.commitPlayerAttack(s)
        assertEquals(1, committed.spellStack.size)
        assertEquals("skill_vladimir_attack", committed.spellStack.first().card.id)
        assertEquals("right1,right2", committed.spellStack.first().targetUnitId)

        val afterSkill = CombatEngine.resolveSpellStack(committed)
        // Left ally untouched
        assertEquals(1, afterSkill.playerBoard.find { it.instanceId == "left1" }?.health)
        // Right allies each took 1 damage (Huyết Đồ: 3 -> 2 from Huyết Minh -> 1 from Attack Skill; Huyết Minh: 5 -> 4 -> 3 -> 2 -> 1)
        assertEquals(1, afterSkill.playerBoard.find { it.instanceId == "right1" }?.health)
        assertEquals(1, afterSkill.playerBoard.find { it.instanceId == "right2" }?.health)
        // Enemy Nexus took: 1 (Huyết Đồ survive from Huyết Minh)
        // + 2 (Lv2 Vladimir drains 1 per right ally) + 1 (Huyết Đồ survive from Attack Skill) = 4 total (30 -> 26)
        assertEquals(26, afterSkill.enemyNexusHp)
        // Player Nexus healed +2 from Lv2 Vladimir Attack Skill (25 -> 27)
        assertEquals(27, afterSkill.playerNexusHp)
    }

    @Test
    fun `nhen cung huyet hau huyet do huyet minh and huyet giam work as specified`() {
        // Nhện Cưng is a 1-cost 2|1 Fearsome Spider
        val spiderCard = CardCatalog.getCard("card_nhen_cung")
        assertEquals(1, spiderCard.cost)
        assertEquals(2, spiderCard.basePower)
        assertEquals(1, spiderCard.baseHealth)
        assertEquals("SPIDER", spiderCard.subtype)
        assertTrue(spiderCard.keywords.contains(Keyword.FEARSOME))

        val skittererHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_frenzied_skitterer"))
        val spiderBoard = UnitOnBoard("sp1", spiderCard, false, 2, 1, 1, setOf(Keyword.FEARSOME))
        val spiderBuffState = vladState(playerBoard = listOf(spiderBoard)).copy(playerHand = listOf(skittererHand))
        val afterSkitterer = CombatEngine.playCardFromHand(spiderBuffState, skittererHand.instanceId)
        assertEquals(3, afterSkitterer.playerBoard.find { it.instanceId == "sp1" }?.power)

        // Huyết Hậu: Play deals 1 to 1 ally, gives +1|+0 & Overwhelm
        val bear = UnitOnBoard("bear1", CardCatalog.getCard("card_badgerbear"), false, 4, 4, 4, emptySet())
        val huyetHauHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_huyet_hau"))
        val hauState = vladState(playerBoard = listOf(bear)).copy(playerHand = listOf(huyetHauHand))
        val afterHau = CombatEngine.playCardFromHand(hauState, huyetHauHand.instanceId, targetUnitId = "bear1")
        val bearAfterHau = afterHau.playerBoard.first { it.instanceId == "bear1" }
        assertEquals(5, bearAfterHau.power)
        assertEquals(3, bearAfterHau.health)
        assertTrue(bearAfterHau.keywords.contains(Keyword.OVERWHELM))

        // Huyết Minh: on summon deals 1 to all other allies (including Huyết Đồ & Huyết Giám), not self
        val huyetDo = UnitOnBoard("hd1", CardCatalog.getCard("card_huyet_do"), false, 2, 3, 3, emptySet())
        val huyetGiam = UnitOnBoard("hg1", CardCatalog.getCard("card_huyet_giam"), false, 3, 3, 3, emptySet())
        val huyetMinhHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_huyet_minh"))
        val minhState = vladState(
            playerBoard = listOf(huyetDo, huyetGiam),
            enemyNexusHp = 30
        ).copy(playerHand = listOf(huyetMinhHand))

        val afterMinh = CombatEngine.playCardFromHand(minhState, huyetMinhHand.instanceId)
        val summonedMinh = afterMinh.playerBoard.first { it.template.id == "card_huyet_minh" }
        assertEquals(5, summonedMinh.health)
        assertEquals(2, afterMinh.playerBoard.first { it.instanceId == "hd1" }.health)
        assertEquals(2, afterMinh.playerBoard.first { it.instanceId == "hg1" }.health)
        assertEquals(29, afterMinh.enemyNexusHp)
        assertEquals(1, afterMinh.playerHand.size)
        val createdCrimsonId = afterMinh.playerHand.single().template.id
        assertTrue(createdCrimsonId in setOf("card_huyet_hau", "card_huyet_do", "card_huyet_minh", "card_huyet_giam"))
    }

    @Test
    fun `no mau tra mau targets followers only and creates copy only if follower survives`() {
        val champ = UnitOnBoard("c1", CardCatalog.getCard("card_vladimir"), false, 5, 5, 5, setOf(Keyword.FEARSOME))
        val healthyFollower = UnitOnBoard("f1", CardCatalog.getCard("card_huyet_giam"), false, 3, 3, 3, emptySet())
        val fragileFollower = UnitOnBoard("f2", CardCatalog.getCard("card_nhen_cung"), false, 2, 1, 1, setOf(Keyword.FEARSOME))
        val spell1 = RoundEngine.createHandInstance(CardCatalog.getCard("card_no_mau_tra_mau"))
        val spell2 = RoundEngine.createHandInstance(CardCatalog.getCard("card_no_mau_tra_mau"))
        assertEquals(SpellSpeed.BURST, spell1.template.spellSpeed)

        val state = vladState(playerBoard = listOf(champ, healthyFollower, fragileFollower))
            .copy(playerHand = listOf(spell1, spell2))

        val (_, validAllies) = CombatEngine.getValidSpellTargetIds(state, spell1.template)
        assertFalse("Champion must not be targetable by Nợ Máu Trả Máu", validAllies.contains("c1"))
        assertTrue(validAllies.contains("f1"))
        assertTrue(validAllies.contains("f2"))

        // Survivor -> copy created in hand
        val afterSurvive = CombatEngine.playCardFromHand(state, spell1.instanceId, targetUnitId = "f1")
        assertEquals(2, afterSurvive.playerBoard.first { it.instanceId == "f1" }.health)
        assertTrue(afterSurvive.playerHand.any { it.template.id == "card_huyet_giam" && it.isCreated })

        // Killed -> NO copy created
        val handCountBeforeKill = afterSurvive.playerHand.size
        val afterKill = CombatEngine.playCardFromHand(afterSurvive, spell2.instanceId, targetUnitId = "f2")
        assertFalse(afterKill.playerBoard.any { it.instanceId == "f2" })
        assertEquals(handCountBeforeKill - 1, afterKill.playerHand.size)
    }

    @Test
    fun `ke du cuoc vui deals 2 to 1 ally and buffs other allies +2 +0 this round only`() {
        val targetAlly = UnitOnBoard("a1", CardCatalog.getCard("card_huyet_do"), false, 2, 3, 3, emptySet())
        val otherAlly = UnitOnBoard("a2", CardCatalog.getCard("card_badgerbear"), false, 4, 4, 4, emptySet())
        val spell = RoundEngine.createHandInstance(CardCatalog.getCard("card_ke_du_cuoc_vui"))
        assertEquals(SpellSpeed.FOCUS, spell.template.spellSpeed)

        val state = vladState(playerBoard = listOf(targetAlly, otherAlly)).copy(playerHand = listOf(spell))
        val afterSpell = CombatEngine.playCardFromHand(state, spell.instanceId, targetUnitId = "a1")

        val a1After = afterSpell.playerBoard.first { it.instanceId == "a1" }
        val a2After = afterSpell.playerBoard.first { it.instanceId == "a2" }
        assertEquals(1, a1After.health)
        assertEquals(2, a1After.power)
        assertEquals(6, a2After.power)

        val nextRound = RoundEngine.advanceToNextRound(afterSpell, mutableListOf())
        assertEquals(4, nextRound.playerBoard.first { it.instanceId == "a2" }.power)
    }

    @Test
    fun `quan doan thiet giap deals 3 to 1 ally and 3 to 1 enemy via skill and summons cleanly if targets missing`() {
        val bear = UnitOnBoard("a1", CardCatalog.getCard("card_badgerbear"), true, 4, 4, 4, emptySet())
        val enemy = UnitOnBoard("e1", CardCatalog.getCard("card_badgerbear"), false, 4, 4, 4, emptySet())
        val unitHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_quan_doan_thiet_giap"))

        val state = vladState(playerBoard = listOf(bear), enemyBoard = listOf(enemy))
            .copy(playerHand = listOf(unitHand))

        val afterPlay = CombatEngine.playCardFromHand(state, unitHand.instanceId, targetUnitId = "a1|e1")
        assertTrue(afterPlay.playerBoard.any { it.template.id == "card_quan_doan_thiet_giap" })
        assertEquals(1, afterPlay.spellStack.size)
        assertEquals("skill_quan_doan_thiet_giap", afterPlay.spellStack.first().card.id)

        val resolved = CombatEngine.resolveSpellStack(afterPlay)
        assertEquals(1, resolved.playerBoard.first { it.instanceId == "a1" }.health)
        assertEquals(1, resolved.enemyBoard.first { it.instanceId == "e1" }.health)

        // Empty enemy board -> still summons 5|1 without queueing skill
        val unitHand2 = RoundEngine.createHandInstance(CardCatalog.getCard("card_quan_doan_thiet_giap"))
        val emptyEnemyState = vladState(playerBoard = listOf(bear)).copy(playerHand = listOf(unitHand2))
        val afterEmptyPlay = CombatEngine.playCardFromHand(emptyEnemyState, unitHand2.instanceId, targetUnitId = null)
        assertTrue(afterEmptyPlay.playerBoard.any { it.template.id == "card_quan_doan_thiet_giap" })
        assertTrue(afterEmptyPlay.spellStack.isEmpty())
    }

    @Test
    fun `huyet thuat thuong vu huyet sac deals 10 to player nexus draws 1 card with -4 cost this round only`() {
        val huyetThuat = RoundEngine.createHandInstance(CardCatalog.getCard("card_huyet_thuat"))
        val topDeckCard = CardCatalog.getCard("card_huyet_minh") // base cost 4
        val state = vladState(
            starLevel = 2,
            playerMana = 5,
            playerNexusHp = 25,
            playerMaxHp = 30
        ).copy(
            playerHand = listOf(huyetThuat),
            playerDrawPile = listOf(
                RoundEngine.createHandInstance(topDeckCard),
                RoundEngine.createHandInstance(CardCatalog.getCard("card_nhen_cung"))
            )
        )

        val queued = CombatEngine.playCardFromHand(state, huyetThuat.instanceId, targetUnitId = "card_thuong_vu_huyet_sac")
        assertEquals(1, queued.spellStack.size)
        assertEquals("card_thuong_vu_huyet_sac", queued.spellStack.first().card.id)
        assertEquals(SpellSpeed.FAST, queued.spellStack.first().card.spellSpeed)

        val resolved = CombatEngine.resolveSpellStack(queued)
        assertEquals(15, resolved.playerNexusHp)
        val drawnInHand = resolved.playerHand.firstOrNull { it.template.id == "card_huyet_minh" }
        assertNotNull(drawnInHand)
        assertEquals(0, resolved.effectivePlayCost(drawnInHand!!))
        assertEquals(4, drawnInHand.roundTempCostReduction)

        // Next round resets temporary -4 cost discount back to 4
        val nextRound = RoundEngine.advanceToNextRound(resolved, mutableListOf())
        val nextRoundCopy = nextRound.playerHand.first { it.template.id == "card_huyet_minh" }
        assertEquals(0, nextRoundCopy.roundTempCostReduction)
        assertEquals(4, nextRound.effectivePlayCost(nextRoundCopy))
    }

    @Test
    fun `huyet thuat ho mau deals 5 to nexus gives temporary spellshield and removes ally from combat`() {
        val ally = UnitOnBoard("a1", CardCatalog.getCard("card_badgerbear"), false, 4, 4, 4, emptySet())
        val huyetThuat = RoundEngine.createHandInstance(CardCatalog.getCard("card_huyet_thuat"))
        val state = vladState(
            starLevel = 2,
            playerNexusHp = 25,
            playerBoard = listOf(ally)
        ).copy(
            phase = CombatPhase.COMBAT_DECLARE_ATTACK_PHASE,
            playerInitiatedCombat = true,
            attackingUnitIds = listOf("a1"),
            playerHand = listOf(huyetThuat)
        )

        val queued = CombatEngine.playCardFromHand(state, huyetThuat.instanceId, targetUnitId = "card_ho_mau|a1")
        assertEquals(1, queued.spellStack.size)
        assertEquals("card_ho_mau", queued.spellStack.first().card.id)

        val resolved = CombatEngine.resolveSpellStack(queued)
        assertEquals(20, resolved.playerNexusHp)
        assertFalse("Ally should be removed from attackingUnitIds", resolved.attackingUnitIds.contains("a1"))
        val buffedAlly = resolved.playerBoard.first { it.instanceId == "a1" }
        assertTrue(buffedAlly.hasSpellShield)
        assertTrue(buffedAlly.keywords.contains(Keyword.SPELLSHIELD))

        // Temporary SpellShield expires at round end
        val nextRound = RoundEngine.advanceToNextRound(resolved, mutableListOf())
        val allyNextRound = nextRound.playerBoard.first { it.instanceId == "a1" }
        assertFalse(allyNextRound.hasSpellShield)
        assertFalse(allyNextRound.keywords.contains(Keyword.SPELLSHIELD))
    }

    @Test
    fun `huyet thuat thuy trieu mau deals unit count spell damage to target and equal damage to player nexus`() {
        val ally1 = UnitOnBoard("a1", CardCatalog.getCard("card_badgerbear"), false, 4, 4, 4, emptySet())
        val ally2 = UnitOnBoard("a2", CardCatalog.getCard("card_huyet_do"), false, 2, 3, 3, emptySet())
        val landmark = UnitOnBoard("lm1", CardCatalog.getCard("card_bieu_tuong_bao_to"), false, 0, 1, 1, emptySet())
        val enemy = UnitOnBoard("e1", CardCatalog.getCard("card_avarosan_hearthguard"), true, 5, 5, 5, emptySet())
        val huyetThuat = RoundEngine.createHandInstance(CardCatalog.getCard("card_huyet_thuat"))

        // 3 non-landmark units on board (ally1, ally2, enemy; landmark excluded) -> 3 spell damage
        val state = vladState(
            starLevel = 2,
            playerNexusHp = 25,
            enemyNexusHp = 30,
            playerBoard = listOf(ally1, ally2, landmark),
            enemyBoard = listOf(enemy)
        ).copy(playerHand = listOf(huyetThuat))

        val queued = CombatEngine.playCardFromHand(state, huyetThuat.instanceId, targetUnitId = "card_thuy_trieu_mau|e1")
        assertEquals(1, queued.spellStack.size)
        assertEquals("card_thuy_trieu_mau", queued.spellStack.first().card.id)

        val resolved = CombatEngine.resolveSpellStack(queued)
        assertEquals(2, resolved.enemyBoard.first { it.instanceId == "e1" }.health)
        assertEquals(22, resolved.playerNexusHp)
    }

    @Test
    fun `vladimir play skill scales both ally and enemy damage with power and relics`() {
        val ally1 = UnitOnBoard("a1", CardCatalog.getCard("card_badgerbear"), true, 4, 10, 10, emptySet())
        val ally2 = UnitOnBoard("a2", CardCatalog.getCard("card_badgerbear"), true, 4, 10, 10, emptySet())
        val enemyTarget = UnitOnBoard("e1", CardCatalog.getCard("card_avarosan_hearthguard"), false, 5, 20, 20, emptySet())
        val stunnedEnemy = UnitOnBoard("e2", CardCatalog.getCard("card_badgerbear"), false, 4, 4, 4, emptySet(), isStunned = true)
        val vladHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_vladimir"))

        // Powers: pow_spell_fury (+1) + P0326 (+2) = +3
        // Relics: R0017 Luden's Tempest (+1) + R0111 Big Guns (+1) + R0137 Whisper (+1 per stunned enemy) = +3
        // Total bonus = +6 -> per ally damage = 1 + 6 = 7 (10 -> 3 HP each), enemy damage = 2 * 7 = 14 (20 -> 6 HP)
        val state = vladState(
            playerMana = 5,
            playerBoard = listOf(ally1, ally2),
            enemyBoard = listOf(enemyTarget, stunnedEnemy)
        ).copy(
            playerHand = listOf(vladHand),
            activePowers = listOf(
                CardCatalog.getPower("pow_spell_fury"),
                CardCatalog.getPower("P0326")
            ),
            equippedRelics = listOf(
                CardCatalog.getRelic("R0017"),
                CardCatalog.getRelic("R0111"),
                CardCatalog.getRelic("R0137")
            )
        )

        val queued = CombatEngine.playCardFromHand(state, vladHand.instanceId, targetUnitId = "a1,a2|e1")
        assertEquals(1, queued.spellStack.size)
        assertEquals(SpellSpeed.SKILL, queued.spellStack.first().card.spellSpeed)

        val oracle = OracleEyeSimulator.simulate(queued)
        assertNotNull(oracle)
        assertEquals(3, oracle!!.playerUnitOutcomes["a1"]?.projectedHealth)
        assertEquals(3, oracle.playerUnitOutcomes["a2"]?.projectedHealth)
        assertEquals(6, oracle.enemyUnitOutcomes["e1"]?.projectedHealth)

        val resolved = CombatEngine.resolveSpellStack(queued)
        assertEquals(3, resolved.playerBoard.first { it.instanceId == "a1" }.health)
        assertEquals(3, resolved.playerBoard.first { it.instanceId == "a2" }.health)
        assertEquals(6, resolved.enemyBoard.first { it.instanceId == "e1" }.health)
    }

    @Test
    fun `vladimir Lv2 attack skill scales both ally damage and enemy nexus drain with power and relics`() {
        val vladLv2 = UnitOnBoard(
            instanceId = "vlad1",
            template = CardCatalog.getCard("card_vladimir"),
            ownerIsPlayer = true,
            power = 6,
            health = 6,
            maxHealth = 6,
            keywords = setOf(Keyword.FEARSOME, Keyword.REGENERATION),
            isLeveledUp = true
        )
        val rightAlly1 = UnitOnBoard("r1", CardCatalog.getCard("card_badgerbear"), true, 4, 6, 6, emptySet())
        val rightAlly2 = UnitOnBoard("r2", CardCatalog.getCard("card_badgerbear"), true, 4, 6, 6, emptySet())
        val stunnedEnemy = UnitOnBoard("e1", CardCatalog.getCard("card_badgerbear"), false, 4, 4, 4, emptySet(), isStunned = true)

        // Powers: pow_spell_fury (+1)
        // Relics: R0017 Luden's Tempest (+1) + R0111 Big Guns (+1) + R0137 Whisper (+1 for 1 stunned enemy) = +3
        // Total bonus = +4 -> per right ally damage & drain = 1 + 4 = 5 (2 right allies -> 5 dmg each, 10 enemy Nexus damage & 10 player Nexus heal)
        val state = vladState(
            playerNexusHp = 15,
            playerMaxHp = 30,
            enemyNexusHp = 30,
            playerBoard = listOf(vladLv2, rightAlly1, rightAlly2),
            enemyBoard = listOf(stunnedEnemy)
        ).copy(
            activePowers = listOf(CardCatalog.getPower("pow_spell_fury")),
            equippedRelics = listOf(
                CardCatalog.getRelic("R0017"),
                CardCatalog.getRelic("R0111"),
                CardCatalog.getRelic("R0137")
            )
        )

        val attackPrep = CombatEngine.enterAttackDeclaration(state).copy(
            attackingUnitIds = listOf("vlad1", "r1", "r2")
        )
        val committed = CombatEngine.commitPlayerAttack(attackPrep)
        assertEquals(1, committed.spellStack.size)
        assertEquals("skill_vladimir_attack", committed.spellStack.first().card.id)
        assertEquals(SpellSpeed.SKILL, committed.spellStack.first().card.spellSpeed)

        // Simulator includes boosted VLADIMIR_ATTACK_SKILL Nexus damage (attackers 6+4+4 = 14 + skill 10 = 24)
        val incoming = CombatSimulator.estimateIncomingNexusDamage(
            attackers = committed.playerBoard,
            blockPairings = emptyMap(),
            defenderBoard = committed.enemyBoard,
            pendingStack = committed.spellStack,
            attackerIsPlayer = true,
            state = committed
        )
        assertEquals(24, incoming)

        val oracle = OracleEyeSimulator.simulate(committed)
        assertNotNull(oracle)
        assertEquals(1, oracle!!.playerUnitOutcomes["r1"]?.projectedHealth)
        assertEquals(1, oracle.playerUnitOutcomes["r2"]?.projectedHealth)
        assertEquals(25, oracle.projectedPlayerNexusHp)
        assertEquals(6, oracle.projectedEnemyNexusHp)

        val afterSkill = CombatEngine.resolveSpellStack(committed)
        // Right allies take scaled 5 damage each (6 -> 1 HP)
        assertEquals(1, afterSkill.playerBoard.first { it.instanceId == "r1" }.health)
        assertEquals(1, afterSkill.playerBoard.first { it.instanceId == "r2" }.health)
        // Enemy Nexus took 5 per right ally = 10 total (30 -> 20)
        assertEquals(20, afterSkill.enemyNexusHp)
        // Player Nexus healed 10 total (15 -> 25)
        assertEquals(25, afterSkill.playerNexusHp)
    }

    @Test
    fun `dinner invitation grants +0 +2 and on Champion Play summons random Crimson follower and creates Huyet Thuat`() {
        val relic = CardCatalog.getRelic("R0190")
        assertEquals("Dinner Invitation", relic.name)
        assertEquals(com.example.model.Rarity.EPIC, relic.rarity)
        assertEquals(0, relic.bonusPower)
        assertEquals(2, relic.bonusHealth)

        val crimsonIds = setOf("card_huyet_hau", "card_huyet_do", "card_huyet_minh", "card_huyet_giam")
        val seenSummonedCrimson = mutableSetOf<String>()

        // Run multiple deterministic RNG seeds to verify random Crimson follower selection, +0|+2 HP on Vlad, and Huyết Thuật creation
        for (seed in 1..25) {
            val vladHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_vladimir"))
            val state = vladState(playerMana = 5).copy(
                equippedRelics = listOf(relic),
                playerHand = listOf(vladHand),
                rngSeed = seed.toLong(),
                rngCounter = 0
            )
            val afterPlay = CombatEngine.playCardFromHand(state, vladHand.instanceId)

            val vladOnBoard = afterPlay.playerBoard.firstOrNull { it.template.id == "card_vladimir" }
            assertNotNull(vladOnBoard)
            assertEquals(5, vladOnBoard!!.power)
            // +0|+2 from Dinner Invitation (base 5 HP -> 7 maxHealth; health 6 if Huyết Minh dealt 1 to allies, else 7)
            assertEquals(7, vladOnBoard.maxHealth)

            val summonedFollower = afterPlay.playerBoard.firstOrNull { it.template.id != "card_vladimir" }
            assertNotNull("Expected a random Crimson follower summoned on seed $seed", summonedFollower)
            assertTrue(summonedFollower!!.template.id in crimsonIds)
            assertTrue(summonedFollower.ownerIsPlayer)
            seenSummonedCrimson.add(summonedFollower.template.id)

            val createdHuyetThuat = afterPlay.playerHand.firstOrNull { it.template.id == "card_huyet_thuat" }
            assertNotNull("Expected Huyết Thuật created in hand", createdHuyetThuat)
            assertTrue(createdHuyetThuat!!.isCreated)
        }
        assertTrue("Expected multiple Crimson followers from random pool, got $seenSummonedCrimson", seenSummonedCrimson.size >= 2)

        // Playing a non-champion follower must NOT trigger Dinner Invitation
        val nonChampHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_huyet_do"))
        val nonChampState = vladState(playerMana = 5).copy(
            equippedRelics = listOf(relic),
            playerHand = listOf(nonChampHand)
        )
        val afterFollowerPlay = CombatEngine.playCardFromHand(nonChampState, nonChampHand.instanceId)
        assertEquals(1, afterFollowerPlay.playerBoard.size)
        assertTrue(afterFollowerPlay.playerHand.none { it.template.id == "card_huyet_thuat" })

        // Edge case: 5 allies already on board -> playing Champion fills 6th slot, no overflow summon; still creates Huyết Thuật
        val fiveAllies = (1..5).map { i ->
            UnitOnBoard("a$i", CardCatalog.getCard("card_nhen_cung"), true, 2, 1, 1, setOf(Keyword.FEARSOME))
        }
        val vladFullBoard = RoundEngine.createHandInstance(CardCatalog.getCard("card_vladimir"))
        val fullBoardState = vladState(playerMana = 5, playerBoard = fiveAllies).copy(
            equippedRelics = listOf(relic),
            playerHand = listOf(vladFullBoard)
        )
        val afterFullBoardPlay = CombatEngine.playCardFromHand(fullBoardState, vladFullBoard.instanceId)
        assertEquals(6, afterFullBoardPlay.playerBoard.size)
        assertEquals(1, afterFullBoardPlay.playerHand.count { it.template.id == "card_huyet_thuat" })
    }
}
