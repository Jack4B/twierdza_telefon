package io.github.jack4b.shield.engine.call

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhoneNumbersTest {

    @Test
    fun `normalizacja polskich numerow`() {
        assertEquals("+48600123456", PhoneNumbers.normalize("600 123 456"))
        assertEquals("+48600123456", PhoneNumbers.normalize("+48 600-123-456"))
        assertEquals("+48600123456", PhoneNumbers.normalize("0048600123456"))
        assertEquals("+48221234567", PhoneNumbers.normalize("(22) 123 45 67"))
    }

    @Test
    fun `numery skrocone zostaja bez kodu kraju`() {
        assertEquals("8080", PhoneNumbers.normalize("8080"))
        assertEquals("112", PhoneNumbers.normalize("112"))
    }

    @Test
    fun `prefiks krajowy zero w innych krajach`() {
        assertEquals("+49301234567", PhoneNumbers.normalize("030 1234567", countryCode = "49"))
        assertEquals("+447700900123", PhoneNumbers.normalize("07700 900123", countryCode = "44"))
    }

    @Test
    fun `pusty lub ukryty numer`() {
        assertNull(PhoneNumbers.normalize(null))
        assertNull(PhoneNumbers.normalize(""))
        assertNull(PhoneNumbers.normalize("Nieznany"))
    }

    @Test
    fun `normalizacja prefiksow`() {
        assertEquals("+48801", PhoneNumbers.normalizePrefix("801"))
        assertEquals("+4470", PhoneNumbers.normalizePrefix("+44 70"))
        assertEquals("+4470", PhoneNumbers.normalizePrefix("0044 70"))
        assertEquals("8080", PhoneNumbers.normalizePrefix("#8080"))
        assertNull(PhoneNumbers.normalizePrefix("abc"))
    }

    @Test
    fun `formatowanie do wyswietlenia`() {
        assertEquals("+48 600 123 456", PhoneNumbers.format("+48600123456"))
        assertEquals("+44 7700 900 123", PhoneNumbers.format("+447700900123"))
        assertEquals("8080", PhoneNumbers.format("8080"))
    }

    @Test
    fun `kod kraju z ISO`() {
        assertEquals("49", PhoneNumbers.countryCodeForIso("DE"))
        assertEquals("48", PhoneNumbers.countryCodeForIso(null))
        assertEquals("48", PhoneNumbers.countryCodeForIso("zz"))
    }
}

class CallScreeningEngineTest {

    private val engine = CallScreeningEngine()
    private val policy = CallPolicy()
    private val spammer = "+48221112233"

    private fun block(value: String, kind: RuleKind = RuleKind.NUMBER) = CallRule(list = RuleList.BLOCK, kind = kind, value = value)
    private fun allow(value: String, kind: RuleKind = RuleKind.NUMBER) = CallRule(list = RuleList.ALLOW, kind = kind, value = value)

    @Test
    fun `nieznany numer bez regul przechodzi`() {
        val d = engine.evaluate(IncomingCall(spammer), emptyList(), policy)
        assertEquals(Decision.ALLOW, d.decision)
        assertEquals(DecisionReason.NO_MATCH, d.reason)
    }

    @Test
    fun `zablokowany numer jest odrzucany`() {
        val rule = block(spammer)
        val d = engine.evaluate(IncomingCall(spammer), listOf(rule), policy)
        assertEquals(Decision.REJECT, d.decision)
        assertEquals(rule, d.rule)
    }

    @Test
    fun `akcja wyciszenia zamiast odrzucenia`() {
        val d = engine.evaluate(IncomingCall(spammer), listOf(block(spammer)), policy.copy(blockAction = BlockAction.SILENCE))
        assertEquals(Decision.SILENCE, d.decision)
    }

    @Test
    fun `prefiks blokuje caly zakres`() {
        val d = engine.evaluate(IncomingCall("+48801555666"), listOf(block("+48801", RuleKind.PREFIX)), policy)
        assertEquals(Decision.REJECT, d.decision)
        assertEquals(DecisionReason.BLOCK_RULE, d.reason)
    }

    @Test
    fun `zaufany numer wygrywa z blokada prefiksu`() {
        val rules = listOf(block("+48801", RuleKind.PREFIX), allow("+48801000000"))
        val d = engine.evaluate(IncomingCall("+48801000000"), rules, policy)
        assertEquals(Decision.ALLOW, d.decision)
        assertEquals(DecisionReason.ALLOW_RULE, d.reason)
    }

    @Test
    fun `kontakt przechodzi mimo blokady prefiksu`() {
        val d = engine.evaluate(IncomingCall("+48801555666", isContact = true), listOf(block("+48801", RuleKind.PREFIX)), policy)
        assertEquals(DecisionReason.CONTACT, d.reason)
    }

    @Test
    fun `kontakt nie jest wyjatkiem gdy opcja wylaczona`() {
        val d = engine.evaluate(
            IncomingCall(spammer, isContact = true),
            listOf(block(spammer)),
            policy.copy(allowContacts = false),
        )
        assertEquals(Decision.REJECT, d.decision)
    }

    @Test
    fun `najdokladniejsza regula wygrywa`() {
        val short = block("+48", RuleKind.PREFIX)
        val long = block("+48801", RuleKind.PREFIX)
        val d = engine.evaluate(IncomingCall("+48801555666"), listOf(short, long), policy)
        assertEquals(long, d.rule)
    }

    @Test
    fun `numer ukryty blokowany tylko gdy wlaczone`() {
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall(null), emptyList(), policy).decision)
        val d = engine.evaluate(IncomingCall(null), emptyList(), policy.copy(blockHidden = true))
        assertEquals(DecisionReason.HIDDEN_NUMBER, d.reason)
    }

    @Test
    fun `nieudana weryfikacja tylko wycisza`() {
        val d = engine.evaluate(IncomingCall(spammer, verification = Verification.FAILED), emptyList(), policy)
        assertEquals(Decision.SILENCE, d.decision)
        assertEquals(DecisionReason.VERIFICATION_FAILED, d.reason)
    }

    @Test
    fun `powtorne polaczenie przechodzi mimo heurystyk ale nie mimo jawnej blokady`() {
        val retry = IncomingCall(spammer, verification = Verification.FAILED, recentAttempts = 1)
        assertEquals(DecisionReason.REPEATED_CALL, engine.evaluate(retry, emptyList(), policy).reason)
        assertEquals(Decision.REJECT, engine.evaluate(retry, listOf(block(spammer)), policy).decision)
    }

    @Test
    fun `baza reputacji blokuje spam`() {
        val engine = CallScreeningEngine { n -> if (n == spammer) ReputationVerdict("PhoneBlock", spam = true, votes = 12) else null }
        val d = engine.evaluate(IncomingCall(spammer), emptyList(), policy)
        assertEquals(DecisionReason.REPUTATION, d.reason)
        assertEquals("PhoneBlock", d.reputation?.source)
    }

    @Test
    fun `wylaczona tarcza przepuszcza wszystko`() {
        val d = engine.evaluate(IncomingCall(spammer), listOf(block(spammer)), policy.copy(enabled = false))
        assertEquals(DecisionReason.SHIELD_OFF, d.reason)
    }
}

class PrefixPackTest {
    private val engine = CallScreeningEngine()

    @Test
    fun `wangiri domyslnie tylko wycisza`() {
        val d = engine.evaluate(IncomingCall("+22212345678"), emptyList(), CallPolicy())
        assertEquals(Decision.SILENCE, d.decision)
        assertEquals(DecisionReason.PREFIX_PACK, d.reason)
        assertEquals("+222", d.rule?.value)
        assertEquals(PrefixPack.WANGIRI, PrefixPack.forPrefix("+222"))
    }

    @Test
    fun `zestaw moze odrzucac, a kontakt i zaufany zawsze przechodza`() {
        val policy = CallPolicy(packAction = BlockAction.REJECT)
        assertEquals(Decision.REJECT, engine.evaluate(IncomingCall("+88212345678"), emptyList(), policy).decision)
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("+88212345678", isContact = true), emptyList(), policy).decision)
        val allow = CallRule(list = RuleList.ALLOW, kind = RuleKind.NUMBER, value = "+88212345678")
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("+88212345678"), listOf(allow), policy).decision)
        // Powtórne połączenie ratuje przed heurystyką.
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("+88212345678", recentAttempts = 1), emptyList(), policy).decision)
    }

    @Test
    fun `numery VoIP 39 tylko gdy wlaczone`() {
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("+48391234567"), emptyList(), CallPolicy()).decision)
        val d = engine.evaluate(IncomingCall("+48391234567"), emptyList(), CallPolicy(prefixPacks = setOf(PrefixPack.PL_VOIP)))
        assertEquals(DecisionReason.PREFIX_PACK, d.reason)
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("+48601234567"), emptyList(), CallPolicy(prefixPacks = setOf(PrefixPack.PL_VOIP))).decision)
    }

    @Test
    fun `kierunek wlasnego kraju nie jest wangiri`() {
        val d = engine.evaluate(IncomingCall("+22512345678", homeCountryCode = "225"), emptyList(), CallPolicy())
        assertEquals(Decision.ALLOW, d.decision)
    }

    @Test
    fun `wyciszanie numerow zagranicznych`() {
        val policy = CallPolicy(silenceForeign = true)
        assertEquals(DecisionReason.FOREIGN_NUMBER, engine.evaluate(IncomingCall("+4915112345678"), emptyList(), policy).reason)
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("+48601234567"), emptyList(), policy).decision)
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("8080"), emptyList(), policy).decision)
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("+4915112345678"), emptyList(), CallPolicy()).decision)
    }
}

class ContactsOnlyTest {
    private val engine = CallScreeningEngine()
    private val policy = CallPolicy(contactsOnly = true)

    @Test
    fun `tylko kontakty i zaufane przechodza`() {
        assertEquals(DecisionReason.CONTACTS_ONLY, engine.evaluate(IncomingCall("+48601234567"), emptyList(), policy).reason)
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("+48601234567", isContact = true), emptyList(), policy).decision)
        val allow = CallRule(list = RuleList.ALLOW, kind = RuleKind.NUMBER, value = "+48601234567")
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("+48601234567"), listOf(allow), policy).decision)
        assertEquals(DecisionReason.CONTACTS_ONLY, engine.evaluate(IncomingCall(null), emptyList(), policy).reason)
        // Ktoś dzwoni drugi raz w ciągu 5 minut — przechodzi (może to pilne).
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall("+48601234567", recentAttempts = 1), emptyList(), policy).decision)
    }
}
