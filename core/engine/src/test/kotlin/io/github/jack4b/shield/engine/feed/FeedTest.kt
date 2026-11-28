package io.github.jack4b.shield.engine.feed

import io.github.jack4b.shield.engine.link.CompositeDomainReputation
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.InMemoryDomainReputation
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.ReputationHit
import io.github.jack4b.shield.engine.link.Verdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class FeedTest {

    @Test
    fun `json urlhaus z escape'ami`() {
        // Surowy string: pojedynczy backslash jak w prawdziwej odpowiedzi API.
        val json = """{"urls":[{"urlhaus_reference":"https:\/\/urlhaus.abuse.ch\/url\/1\/","url":"http:\/\/evil\u002Dhost.example\/a"}]}"""
        assertEquals(listOf(FeedEntry("evil-host.example", null)), FeedParser.parse(FeedFormat.URLHAUS_JSON, json))
        assertEquals("http://x/a b", FeedParser.unescapeJson("http:\\/\\/x\\/a\\u0020b"))
    }

    private val openPhishSample = """
        http://f0undersfirm.com/home
        https://www.hadiah-telkomsel95.blogspot.com/
        https://hadiah-telkomsel95.blogspot.com/
        http://5fbd3-4pl-ih6s-05yzn-20-10-2026-aa.pages.dev/
        https://docs.google.com/forms/d/e/1FAIpQLSfake/viewform
        http://aditya18633.github.io/First-project_Amazon-clone
        https://blogspot.com/
        not a url
    """.trimIndent()

    private fun index(text: String = openPhishSample, format: FeedFormat = FeedFormat.PLAIN_URLS): FeedIndex =
        FeedParser.parse(format, text).fold(FeedIndex.Builder()) { b, e -> b.add(e, "OpenPhish") }.build()

    @Test
    fun `parser odrzuca smieci i duplikaty`() {
        val entries = FeedParser.parse(FeedFormat.PLAIN_URLS, openPhishSample)
        assertEquals(5, entries.size) // www/bez www to ten sam host, blogspot.com pominięty, "not a url" pominięty
        assertEquals(FeedEntry("docs.google.com", "/forms/d/e/1faipqlsfake/viewform"), entries.first { it.host == "docs.google.com" })
    }

    @Test
    fun `host z feedu i jego subdomeny sa blokowane`() {
        val idx = index()
        assertIs<ReputationHit.Blocked>(idx.lookup("f0undersfirm.com", "/inna/strona"))
        assertIs<ReputationHit.Blocked>(idx.lookup("login.f0undersfirm.com", "/"))
        assertIs<ReputationHit.Blocked>(idx.lookup("www.hadiah-telkomsel95.blogspot.com", "/"))
    }

    @Test
    fun `platforma hostingowa nie jest blokowana w calosci`() {
        val idx = index()
        assertNull(idx.lookup("blogspot.com", "/"))
        assertNull(idx.lookup("inny-blog.blogspot.com", "/"))
        assertNull(idx.lookup("pages.dev", "/"))
    }

    @Test
    fun `na hostach wspoldzielonych liczy sie sciezka`() {
        val idx = index()
        assertIs<ReputationHit.Blocked>(idx.lookup("docs.google.com", "/forms/d/e/1FAIpQLSfake/viewform"))
        assertNull(idx.lookup("docs.google.com", "/document/d/moj-dokument/edit"))
        assertNull(idx.lookup("docs.google.com", "/forms/d/e/1FAIpQLSfakeX/viewform"), "granica segmentu ścieżki")
    }

    @Test
    fun `csv urlhaus`() {
        val csv = """
            ################################################################
            # abuse.ch URLhaus Database Dump (CSV - recent URLs)           #
            ################################################################
            # id,dateadded,url,url_status,last_online,threat,tags,urlhaus_link,reporter
            "3123456","2026-11-27 10:00:00","http://198.51.100.7:8080/bins/mozi.m","online","2026-11-27 10:00:00","malware_download","elf,mozi","https://urlhaus.abuse.ch/url/3123456/","abuse_ch"
            "3123457","2026-11-27 10:05:00","https://evil-cdn.example/payload.apk","online","","malware_download","apk","https://urlhaus.abuse.ch/url/3123457/","someone"
        """.trimIndent()
        val entries = FeedParser.parse(FeedFormat.URLHAUS_CSV, csv)
        assertEquals(listOf(FeedEntry("198.51.100.7", null), FeedEntry("evil-cdn.example", null)), entries)
    }

    @Test
    fun `analizator linkow uzywa indeksu feedu`() {
        val analyzer = LinkAnalyzer(index())
        val report = assertNotNull(analyzer.analyze("https://f0undersfirm.com/login"))
        assertEquals(Verdict.DANGEROUS, report.verdict)
        assertEquals("OpenPhish", report.findings.first { it.code == FindingCode.BLOCKLISTED }.detail)
    }

    @Test
    fun `zaufanie uzytkownika ma pierwszenstwo przed feedem`() {
        val reputation = CompositeDomainReputation(
            listOf(InMemoryDomainReputation(trusted = mapOf("f0undersfirm.com" to "Twoja reguła")), index()),
        )
        assertIs<ReputationHit.Trusted>(reputation.lookup("f0undersfirm.com", "/"))
    }
}

class RulesCsvTest {

    @Test
    fun `eksport i import daja te same reguly`() {
        val records = listOf(
            RuleRecord(RuleRecordType.NUMBER, RuleRecordList.BLOCK, "+48221112233"),
            RuleRecord(RuleRecordType.PREFIX, RuleRecordList.ALLOW, "+48801"),
            RuleRecord(RuleRecordType.KEYWORD, RuleRecordList.BLOCK, "dopłata, pilne"),
            RuleRecord(RuleRecordType.TRUSTED_SENDER, RuleRecordList.ALLOW, "Mama \"domowy\""),
        )
        val parsed = RulesCsv.parse(RulesCsv.write(records))
        assertEquals(records, parsed.records)
        assertEquals(emptyList(), parsed.skippedLines)
    }

    @Test
    fun `gole numery jako blokady i raport pominietych linii`() {
        val text = "﻿# moja lista\n+48 600 123 456\n221112233\nto nie numer\n12\n"
        val parsed = RulesCsv.parse(text)
        assertEquals(
            listOf("+48 600 123 456", "221112233"),
            parsed.records.map { it.value },
        )
        assertEquals(listOf(4, 5), parsed.skippedLines)
    }

    @Test
    fun `nieznany typ jest pomijany`() {
        val parsed = RulesCsv.parse("type,list,value\nemail,block,a@b.pl\nnumber,BLOCK,+48221112233")
        assertEquals(1, parsed.records.size)
        assertEquals(listOf(2), parsed.skippedLines)
    }
}

/** Sprawdzenie na prawdziwym pliku: `OPENPHISH_SAMPLE=/ścieżka/feed.txt ./gradlew :core:engine:test`. */
class RealFeedSampleTest {
    @Test
    fun `prawdziwy feed openphish`() {
        val path = System.getenv("OPENPHISH_SAMPLE")?.takeIf { it.isNotBlank() } ?: return
        val text = java.io.File(path).readText()
        val entries = FeedParser.parse(FeedFormat.PLAIN_URLS, text)
        val index = entries.fold(FeedIndex.Builder()) { b, e -> b.add(e, "OpenPhish") }.build()
        println("REAL_FEED lines=${text.lines().count { it.isNotBlank() }} entries=${entries.size} indexed=${index.size} pathEntries=${entries.count { it.path != null }}")
        for (safe in listOf("google.com", "docs.google.com", "github.com", "blogspot.com", "pages.dev", "weebly.com", "github.io", "allegro.pl", "inpost.pl")) {
            assertNull(index.lookup(safe, "/"), "Nie wolno blokować: $safe")
        }
    }
}

class HostsFormatTest {
    @Test
    fun `plik hosts KADhosts`() {
        val text = """
            # Title: KADhosts
            # License: CC BY-SA 4.0
            127.0.0.1 localhost
            0.0.0.0 0.0.0.0
            0.0.0.0 5tysiecy.pl
            0.0.0.0 abc.amaretto.xja.pl # komentarz
            0.0.0.0    tab-i-spacje.com
            127.0.0.1 inny-zlew.net
            golna-domena.pl
            0.0.0.0 blogspot.com
            0.0.0.0 docs.google.com
            ::1 ip6-localhost
            1.2.3.4 nie-zlew.pl
        """.trimIndent()
        val hosts = FeedParser.parse(FeedFormat.HOSTS, text).map { it.host }.toSet()
        assertEquals(setOf("5tysiecy.pl", "abc.amaretto.xja.pl", "tab-i-spacje.com", "inny-zlew.net", "golna-domena.pl"), hosts)
    }
}

/** Prawdziwe listy: `KADHOSTS_SAMPLE=… HAGEZI_SAMPLE=… ./gradlew :core:engine:test --tests '*RealPolishListsTest*'`. */
class RealPolishListsTest {
    private val safe = listOf(
        "google.com", "docs.google.com", "github.com", "blogspot.com", "pages.dev", "github.io", "allegro.pl", "olx.pl",
        "inpost.pl", "gov.pl", "mbank.pl", "pkobp.pl", "onet.pl", "wp.pl", "interia.pl", "facebook.com", "youtube.com",
        "poczta-polska.pl", "pocztapolska.pl", "ing.pl", "santander.pl", "revolut.com", "blik.com", "vinted.pl", "dpd.com",
    )

    private fun check(env: String, format: FeedFormat, name: String) {
        val path = System.getenv(env)?.takeIf { it.isNotBlank() } ?: return
        val text = java.io.File(path).readText()
        val entries = FeedParser.parse(format, text)
        val index = entries.fold(FeedIndex.Builder()) { b, e -> b.add(e, name) }.build()
        println("REAL_$name lines=${text.lines().count { it.isNotBlank() && !it.startsWith("#") }} entries=${entries.size} pl=${entries.count { it.host.endsWith(".pl") }}")
        for (domain in safe) assertNull(index.lookup(domain, "/"), "Nie wolno blokować: $domain")
    }

    @Test fun kadhosts() = check("KADHOSTS_SAMPLE", FeedFormat.HOSTS, "KADhosts")

    @Test fun hagezi() = check("HAGEZI_SAMPLE", FeedFormat.PLAIN_DOMAINS, "HaGeZi")
}

/** Sprawdzenie na prawdziwej odpowiedzi API: `URLHAUS_SAMPLE=/ścieżka/recent.json ./gradlew :core:engine:test`. */
class RealUrlhausSampleTest {
    @Test
    fun `prawdziwa odpowiedz urlhaus`() {
        val path = System.getenv("URLHAUS_SAMPLE")?.takeIf { it.isNotBlank() } ?: return
        val entries = FeedParser.parse(FeedFormat.URLHAUS_JSON, java.io.File(path).readText())
        val index = entries.fold(FeedIndex.Builder()) { b, e -> b.add(e, "URLhaus") }.build()
        println("REAL_URLHAUS entries=${entries.size} pathEntries=${entries.count { it.path != null }}")
        for (safe in listOf("github.com", "raw.githubusercontent.com", "google.com", "docs.google.com", "allegro.pl")) {
            assertNull(index.lookup(safe, "/"), "Nie wolno blokować: $safe")
        }
        assertNull(index.lookup("github.com", "/jack4b/twierdza_telefon"), "Cudze repozytorium nie może być blokowane")
    }
}

class PhoneBlockParserTest {
    @Test
    fun `lista blokad phoneblock`() {
        val json = """
            {"numbers":[
              {"phone":"+49123456789","votes":42,"rating":"C_POLL","lastActivity":1700000000000},
              {"phone":"0048221112233","votes":4,"rating":"G_FRAUD"},
              {"phone":"0221112233","votes":10},
              {"phone":"+48600111222","votes":0}
            ],"version":1234}
        """.trimIndent()
        val feed = PhoneBlockParser.parse(json)
        assertEquals(1234L, feed.version)
        assertEquals(
            listOf(
                NumberEntry("+49123456789", 42, "C_POLL"),
                NumberEntry("+48221112233", 4, "G_FRAUD"),
                NumberEntry("+48600111222", 0, null),
            ),
            feed.entries,
        )
    }

    @Test
    fun `smieci nie wywracaja parsera`() {
        assertEquals(NumberFeed(emptyList(), null), PhoneBlockParser.parse("<html>"))
    }
}

class HashFeedParserTest {
    private val a = "a".repeat(64)
    private val b = "B".repeat(64)

    @Test
    fun `malwarebazaar apk`() {
        val json = """{"query_status":"ok","data":[
            {"sha256_hash":"$a","signature":"SpyNote","file_type":"apk"},
            {"sha256_hash":"$b","signature":null},
            {"sha256_hash":"nie-hash","signature":"X"}]}"""
        assertEquals(listOf(HashEntry(a, "SpyNote"), HashEntry(b.lowercase(), null)), HashFeedParser.malwareBazaar(json))
    }

    @Test
    fun `threatfox tylko sha256`() {
        val json = """{"data":[
            {"ioc":"$a","ioc_type":"sha256_hash","malware_printable":"Remcos"},
            {"ioc":"evil.example","ioc_type":"domain","malware_printable":"X"},
            {"ioc":"$b","ioc_type":"sha256_hash","malware_printable":"Unknown malware"}]}"""
        assertEquals(listOf(HashEntry(a, "Remcos"), HashEntry(b.lowercase(), null)), HashFeedParser.threatFox(json))
    }
}
