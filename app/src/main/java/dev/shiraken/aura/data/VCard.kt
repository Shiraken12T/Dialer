package dev.shiraken.aura.data

import java.io.ByteArrayOutputStream
import java.util.Base64

/** One contact as it travels through a backup file. Types are vCard words: CELL, HOME, WORK… */
class BackupCard(
    val name: String = "",
    val given: String = "",
    val family: String = "",
    val phones: List<Pair<String, String>> = emptyList(),
    val emails: List<Pair<String, String>> = emptyList(),
    val company: String = "",
    val title: String = "",
    val address: String = "",
    val website: String = "",
    val birthday: String = "",
    val nickname: String = "",
    val note: String = "",
    val photo: ByteArray? = null,
    val starred: Boolean = false,
    /** SocialNetwork name to handle. */
    val socials: List<Pair<String, String>> = emptyList(),
    /** Label to value. */
    val fields: List<Pair<String, String>> = emptyList(),
)

/**
 * vCard 3.0 writer and a tolerant reader (2.1 to 4.0), so backups open in Google Contacts and
 * files exported by other phones can be restored. Aura-only data uses X-AURA-* lines, which other
 * apps ignore.
 */
object VCard {
    fun write(card: BackupCard): String {
        val out = StringBuilder()
        fun line(text: String) {
            // Fold long lines: continuation lines start with a space.
            var i = 0
            while (i < text.length) {
                var end = minOf(text.length, i + if (i == 0) 75 else 74)
                if (end < text.length && Character.isHighSurrogate(text[end - 1])) end--
                if (i > 0) out.append(' ')
                out.append(text, i, end).append("\r\n")
                i = end
            }
        }
        line("BEGIN:VCARD")
        line("VERSION:3.0")
        line("N:${esc(card.family)};${esc(card.given)};;;")
        line("FN:${esc(card.name)}")
        card.phones.forEach { (v, t) -> line("TEL;TYPE=$t:${esc(v)}") }
        card.emails.forEach { (v, t) -> line("EMAIL;TYPE=$t:${esc(v)}") }
        if (card.company.isNotBlank()) line("ORG:${esc(card.company)}")
        if (card.title.isNotBlank()) line("TITLE:${esc(card.title)}")
        if (card.address.isNotBlank()) line("ADR;TYPE=HOME:;;${esc(card.address)};;;;")
        if (card.website.isNotBlank()) line("URL:${esc(card.website)}")
        if (card.birthday.isNotBlank()) line("BDAY:${esc(card.birthday)}")
        if (card.nickname.isNotBlank()) line("NICKNAME:${esc(card.nickname)}")
        if (card.note.isNotBlank()) line("NOTE:${esc(card.note)}")
        if (card.starred) line("X-AURA-STARRED:1")
        card.socials.forEach { (n, h) -> line("X-AURA-SOCIAL;TYPE=$n:${esc(h)}") }
        card.fields.forEach { (l, v) -> line("X-AURA-FIELD:${esc(l)};${esc(v)}") }
        card.photo?.let { line("PHOTO;ENCODING=b;TYPE=JPEG:${Base64.getEncoder().encodeToString(it)}") }
        line("END:VCARD")
        return out.toString()
    }

    private fun esc(v: String) = v.replace("\\", "\\\\").replace("\r\n", "\n").replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;")

    /** Splits on unescaped semicolons and removes the escapes. */
    private fun parts(v: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < v.length) {
            val ch = v[i]
            if (ch == '\\' && i + 1 < v.length) {
                val n = v[i + 1]
                cur.append(if (n == 'n' || n == 'N') '\n' else n)
                i += 2
                continue
            }
            if (ch == ';') { out += cur.toString(); cur.clear() } else cur.append(ch)
            i++
        }
        out += cur.toString()
        return out
    }

    private fun text(v: String) = parts(v).joinToString(";")

    private fun unfold(source: String): List<String> {
        val lines = ArrayList<StringBuilder>()
        var quotedPrintable = false
        source.removePrefix("﻿").split('\n').forEach { raw ->
            val l = raw.removeSuffix("\r")
            val last = lines.lastOrNull()
            when {
                // vCard 2.1 quoted-printable continues after a trailing "=".
                quotedPrintable && last != null && last.endsWith("=") -> { last.setLength(last.length - 1); last.append(l) }
                last != null && (l.startsWith(" ") || l.startsWith("\t")) -> last.append(l, 1, l.length)
                else -> {
                    lines += StringBuilder(l)
                    quotedPrintable = l.substringBefore(':').uppercase().contains("QUOTED-PRINTABLE")
                }
            }
        }
        return lines.map { it.toString() }
    }

    private fun decodeQuotedPrintable(v: String): String {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < v.length) {
            val hex = if (v[i] == '=' && i + 2 < v.length) v.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (hex != null) { out.write(hex); i += 3 } else {
                val bytes = v[i].toString().toByteArray(Charsets.UTF_8)
                out.write(bytes, 0, bytes.size)
                i++
            }
        }
        return out.toString("UTF-8")
    }

    private fun kind(params: List<String>, vararg known: String): String =
        known.firstOrNull { k -> params.any { p -> p.substringAfter('=').split(',').any { it.equals(k, ignoreCase = true) } } } ?: "OTHER"

    fun parse(source: String): List<BackupCard> {
        val cards = ArrayList<BackupCard>()
        var fields: MutableList<Triple<String, List<String>, String>>? = null
        unfold(source).forEach { line ->
            val colon = line.indexOf(':')
            if (colon < 0) return@forEach
            val head = line.substring(0, colon).split(';')
            val key = head[0].substringAfterLast('.').trim().uppercase()
            val params = head.drop(1)
            var value = line.substring(colon + 1)
            when {
                key == "BEGIN" && value.trim().equals("VCARD", true) -> fields = ArrayList()
                key == "END" && value.trim().equals("VCARD", true) -> {
                    fields?.let { cards += build(it) }
                    fields = null
                }
                else -> {
                    if (params.any { it.uppercase().endsWith("QUOTED-PRINTABLE") }) value = decodeQuotedPrintable(value)
                    fields?.add(Triple(key, params, value))
                }
            }
        }
        return cards
    }

    private fun build(lines: List<Triple<String, List<String>, String>>): BackupCard {
        var name = ""; var given = ""; var family = ""; var company = ""; var title = ""; var address = ""
        var website = ""; var birthday = ""; var nickname = ""; var note = ""; var photo: ByteArray? = null; var starred = false
        val phones = ArrayList<Pair<String, String>>()
        val emails = ArrayList<Pair<String, String>>()
        val socials = ArrayList<Pair<String, String>>()
        val custom = ArrayList<Pair<String, String>>()
        lines.forEach { (key, params, value) ->
            when (key) {
                "FN" -> name = text(value).trim()
                "N" -> parts(value).let { family = it.getOrElse(0) { "" }.trim(); given = it.getOrElse(1) { "" }.trim() }
                "TEL" -> text(value).removePrefix("tel:").trim().takeIf { it.isNotEmpty() }?.let { phones += it to kind(params, "CELL", "WORK", "HOME", "MAIN") }
                "EMAIL" -> text(value).trim().takeIf { it.isNotEmpty() }?.let { emails += it to kind(params, "WORK", "HOME") }
                "ORG" -> company = parts(value).first().trim()
                "TITLE" -> title = text(value).trim()
                "ADR" -> if (address.isEmpty()) address = parts(value).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
                "URL" -> if (website.isEmpty()) website = text(value).trim()
                "BDAY" -> birthday = text(value).trim()
                "NICKNAME" -> nickname = text(value).trim()
                "NOTE" -> note = text(value)
                "X-AURA-STARRED" -> starred = value.trim() == "1"
                "X-AURA-SOCIAL" -> params.firstOrNull()?.substringAfter('=')?.let { socials += it to text(value) }
                "X-AURA-FIELD" -> parts(value).let { custom += it.getOrElse(0) { "Field" } to it.drop(1).joinToString(";") }
                "PHOTO" -> {
                    val data = if (value.startsWith("data:")) value.substringAfter("base64,", "") else value
                    if (!data.startsWith("http")) photo = runCatching { Base64.getMimeDecoder().decode(data.trim()) }.getOrNull()?.takeIf { it.size > 32 }
                }
            }
        }
        if (name.isEmpty()) name = listOf(given, family).filter { it.isNotEmpty() }.joinToString(" ")
        return BackupCard(name, given, family, phones, emails, company, title, address, website, birthday, nickname, note, photo, starred, socials, custom)
    }
}
