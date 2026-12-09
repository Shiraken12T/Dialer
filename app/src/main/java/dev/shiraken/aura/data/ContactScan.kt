package dev.shiraken.aura.data

/** Contact details read from a QR code or a photographed business card. */
data class Scanned(
    val name: String = "",
    val phones: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val company: String = "",
    val title: String = "",
    val website: String = "",
    val address: String = "",
) {
    val isEmpty: Boolean get() = name.isBlank() && phones.isEmpty() && emails.isEmpty() && company.isBlank()
}

/**
 * Turns scanned text into contact fields. QR codes: vCard, MECARD, tel: and bare numbers.
 * Business cards: heuristics over the recognised lines (phones, emails, websites by pattern; name,
 * job title, company and address by shape and keywords). Plain Kotlin, so it's unit-tested.
 */
object ContactScan {
    private val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val phone = Regex("(?:\\+|\\b)\\d[\\d\\s().-]{5,18}\\d")
    private val web = Regex("(?i)\\b(?:https?://)?(?:www\\.)?[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:com|in|net|org|io|co|dev|app|biz|info|me|ai|uk|us|de|tech|store)(?:/\\S*)?\\b")
    private val companyWords = Regex(
        "(?i)\\b(pvt|private|ltd|limited|llp|llc|inc|corp|corporation|company|co\\.|gmbh|plc|technologies|technology|tech|solutions|systems|services|industries|enterprises|group|studio|labs|consulting|associates|agency|bank|hospital|clinic|university|college|school)\\b",
    )
    private val titleWords = Regex(
        "(?i)\\b(ceo|cto|cfo|coo|founder|co-founder|director|manager|engineer|developer|designer|consultant|officer|executive|head|lead|president|vice|partner|analyst|architect|specialist|sales|marketing|owner|proprietor|advocate|doctor|dr\\.|professor|associate|intern|accountant|chairman|secretary)\\b",
    )
    private val addressWords = Regex(
        "(?i)\\b(road|rd\\.?|street|st\\.|avenue|ave|lane|nagar|sector|floor|building|bldg|tower|plot|block|colony|marg|phase|park|near|opp\\.?|pin|pincode|city|district|state|suite|no\\.)\\b|\\b\\d{6}\\b",
    )
    private val labelPrefix = Regex("(?i)^(tel|phone|ph|mob|mobile|cell|m|t|o|off|office|fax|f|email|e-mail|e|web|website|w)\\s*[:.]\\s*")

    fun fromQr(raw: String): Scanned? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        return when {
            text.startsWith("BEGIN:VCARD", ignoreCase = true) -> VCard.parse(text).firstOrNull()?.let { card ->
                Scanned(
                    name = card.name.ifBlank { listOf(card.given, card.family).filter { it.isNotBlank() }.joinToString(" ") },
                    phones = card.phones.map { it.first },
                    emails = card.emails.map { it.first },
                    company = card.company, title = card.title, website = card.website, address = card.address,
                )
            }
            text.startsWith("MECARD:", ignoreCase = true) -> fromMeCard(text.substring(7))
            text.startsWith("tel:", ignoreCase = true) -> Scanned(phones = listOf(text.substring(4).trim()))
            text.startsWith("mailto:", ignoreCase = true) -> Scanned(emails = listOf(text.substring(7).substringBefore('?').trim()))
            text.count { it.isDigit() } in 6..15 && text.all { it.isDigit() || it in "+ ()-." } -> Scanned(phones = listOf(text))
            else -> null
        }
    }

    private fun fromMeCard(body: String): Scanned {
        val fields = body.split(';').mapNotNull { f ->
            val k = f.substringBefore(':', "").uppercase()
            val v = f.substringAfter(':', "").replace("\\,", ",").replace("\\:", ":").trim()
            if (k.isEmpty() || v.isEmpty()) null else k to v
        }
        fun all(k: String) = fields.filter { it.first == k }.map { it.second }
        val n = all("N").firstOrNull().orEmpty().let { if (',' in it) it.split(',').reversed().joinToString(" ") { s -> s.trim() } else it }
        return Scanned(
            name = n, phones = all("TEL"), emails = all("EMAIL"),
            company = all("ORG").firstOrNull().orEmpty(), website = all("URL").firstOrNull().orEmpty(),
            address = all("ADR").firstOrNull().orEmpty(),
        )
    }

    fun fromCardText(text: String): Scanned {
        val lines = text.lines().map { it.trim().trim('|', '•', '·', ',') .trim() }.filter { it.isNotEmpty() }
        val emails = email.findAll(text).map { it.value }.distinct().toList()
        val phones = phone.findAll(text).map { it.value.trim() }
            .filter { p -> p.count(Char::isDigit) in 7..15 }
            .filterNot { p -> emails.any { e -> p in e } }
            .distinctBy { it.filter(Char::isDigit).takeLast(9) }
            .toList()
        // Look for websites with the emails removed, so an email's domain isn't mistaken for one.
        val website = lines.asSequence()
            .map { labelPrefix.replace(email.replace(it, " "), "") }
            .flatMap { web.findAll(it).map { m -> m.value } }
            .firstOrNull()
            .orEmpty()

        // Lines that are only contact details are not name / company candidates.
        fun isDetail(l: String): Boolean {
            val stripped = labelPrefix.replace(l, "")
            return email.containsMatchIn(l) || (phone.containsMatchIn(stripped) && stripped.count(Char::isDigit) >= 7 && stripped.count(Char::isLetter) < 4) ||
                (website.isNotEmpty() && l.contains(website, ignoreCase = true))
        }
        val words = lines.filterNot(::isDetail)

        val title = words.firstOrNull { titleWords.containsMatchIn(it) && !companyWords.containsMatchIn(it) && it.length <= 60 }.orEmpty()
        val company = words.firstOrNull { companyWords.containsMatchIn(it) && it != title }.orEmpty()
        val address = words.filter { it != title && it != company && addressWords.containsMatchIn(it) }.joinToString(", ")
        // The name: an early line of 1–4 words, letters only, that isn't the title, company or address.
        val name = words.take(6).firstOrNull { l ->
            l != title && l != company && !addressWords.containsMatchIn(l) && !companyWords.containsMatchIn(l) && !titleWords.containsMatchIn(l) &&
                l.split(Regex("\\s+")).size in 1..4 && l.all { it.isLetter() || it == ' ' || it == '.' || it == '\'' || it == '-' } &&
                l.count(Char::isLetter) >= 3
        }?.let(::tidyName).orEmpty()
        return Scanned(name = name, phones = phones, emails = emails, company = company, title = title, website = website, address = address)
    }

    /** "RAHUL SHARMA" -> "Rahul Sharma"; mixed case is left alone. */
    private fun tidyName(n: String): String =
        if (n == n.uppercase()) n.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } } else n
}
