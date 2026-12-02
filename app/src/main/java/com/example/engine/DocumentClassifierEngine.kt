package com.example.engine

import com.example.data.model.DocumentCategory
import com.example.data.model.MediaItem

data class DocumentClassificationResult(
    val category: DocumentCategory,
    val confidence: Float,
    val sourceLevel: String // OCR, RULES, SCORER
)

/**
 * Three-level offline document classification engine:
 * Level 1: OCR text + QR/barcode signals
 * Level 2: Deterministic multilingual keyword/pattern + metadata/aspect rules
 * Level 3: Multi-feature weighted lexical scorer with conservative fallback to OTHER_DOCUMENTS
 */
class DocumentClassifierEngine {

    private data class WeightedRule(
        val category: DocumentCategory,
        val strongTokens: List<String>,
        val mediumTokens: List<String>,
        val regexHints: List<Regex> = emptyList()
    )

    private val rules: List<WeightedRule> = listOf(
        WeightedRule(
            category = DocumentCategory.IDENTITY,
            strongTokens = listOf(
                "passport", "aadhaar", "aadhar", "uidai", "permanent account number",
                "income tax department", "driver license", "driving licence", "voter id",
                "election commission", "national id", "government of india", "citizen",
                "social security", "date of birth", "identification card", "student id",
                "employee id", "आधार", "पैन", "पासपोर्ट"
            ),
            mediumTokens = listOf("dob", "gender", "nationality", "issued", "expiry", "valid thru", "republic"),
            regexHints = listOf(
                Regex("\\b[A-Z]{5}[0-9]{4}[A-Z]\\b"), // PAN pattern
                Regex("\\b\\d{4}\\s\\d{4}\\s\\d{4}\\b") // 12-digit ID pattern
            )
        ),
        WeightedRule(
            category = DocumentCategory.RECEIPTS,
            strongTokens = listOf(
                "receipt", "cash memo", "pos", "thank you for shopping", "change due",
                "subtotal", "sub total", "grand total", "order #", "store #", "cashier",
                "merchant copy", "customer copy", "रसीद"
            ),
            mediumTokens = listOf("total", "tax", "gst", "cgst", "sgst", "vat", "qty", "item", "paid", "cash", "card"),
            regexHints = listOf(Regex("(₹|\\$|€|£|rs\\.?|inr)\\s?\\d+[.,]?\\d*"))
        ),
        WeightedRule(
            category = DocumentCategory.INVOICES_BILLS,
            strongTokens = listOf(
                "invoice", "tax invoice", "bill to", "due date", "electricity bill",
                "water bill", "gas bill", "broadband bill", "mobile bill", "postpaid",
                "billing period", "amount due", "payable", "gstin", "invoice no", "bill no",
                "बिल", "इनवॉइस"
            ),
            mediumTokens = listOf("balance due", "statement", "charges", "tariff", "meter", "consumer no", "hsn"),
            regexHints = listOf(Regex("\\binv[-# ]?\\d{3,}\\b", RegexOption.IGNORE_CASE))
        ),
        WeightedRule(
            category = DocumentCategory.PAYMENT_BANKING,
            strongTokens = listOf(
                "payment successful", "paid to", "transaction id", "utr", "upi", "ifsc",
                "neft", "rtgs", "imps", "bank statement", "account number", "debited",
                "credited", "google pay", "phonepe", "paytm", "razorpay", "stripe",
                "wire transfer", "cheque", "check", "बैंक", "भुगतान"
            ),
            mediumTokens = listOf("transfer", "wallet", "balance", "beneficiary", "reference no", "ref id", "completed")
        ),
        WeightedRule(
            category = DocumentCategory.TICKETS_BOOKINGS,
            strongTokens = listOf(
                "boarding pass", "pnr", "flight", "seat", "gate", "terminal",
                "departure", "arrival", "e-ticket", "train ticket", "bus ticket",
                "irctc", "booking confirmed", "reservation", "check-in", "check-out",
                "hotel booking", "itinerary", "passenger", "टिकट"
            ),
            mediumTokens = listOf("coach", "berth", "platform", "airlines", "luggage", "baggage", "confirmation code")
        ),
        WeightedRule(
            category = DocumentCategory.EVENT_INFO,
            strongTokens = listOf(
                "invitation", "rsvp", "event", "concert", "conference", "webinar",
                "workshop", "festival", "exhibition", "seminar", "venue", "entry pass",
                "admit one", "schedule", "agenda", "keynote", "कार्यक्रम"
            ),
            mediumTokens = listOf("doors open", "guest", "auditorium", "hall", "stage", "lineup", "passes")
        ),
        WeightedRule(
            category = DocumentCategory.MENUS,
            strongTokens = listOf(
                "menu", "starters", "appetizers", "main course", "beverages", "desserts",
                "chef special", "combo", "dine-in", "takeaway", "veg", "non-veg",
                "biryani", "pasta", "espresso", "latte", "cocktail", "मेनू"
            ),
            mediumTokens = listOf("soup", "salad", "pizza", "burger", "grill", "spicy", "serves", "platter")
        ),
        WeightedRule(
            category = DocumentCategory.RECIPES,
            strongTokens = listOf(
                "ingredients", "instructions", "prep time", "cook time", "servings",
                "tablespoon", "teaspoon", "tbsp", "tsp", "preheat", "simmer", "bake",
                "recipe", "whisk", "marinate", "रेसिपी", "सामग्री"
            ),
            mediumTokens = listOf("cups", "grams", "chopped", "slice", "boil", "fry", "garnish", "oven")
        ),
        WeightedRule(
            category = DocumentCategory.MEDICAL_HEALTH,
            strongTokens = listOf(
                "prescription", "rx", "diagnosis", "patient", "doctor", "dr.", "clinic",
                "hospital", "pathology", "lab report", "blood test", "hemoglobin",
                "dosage", "tablet", "capsule", "pharmacy", "vaccination", "medical",
                "प्रिस्क्रिप्शन", "रिपोर्ट"
            ),
            mediumTokens = listOf("mg", "ml", "daily", "morning", "night", "reference range", "specimen", "consult")
        ),
        WeightedRule(
            category = DocumentCategory.CERTIFICATES,
            strongTokens = listOf(
                "certificate of", "this is to certify", "hereby certifies", "awarded to",
                "diploma", "degree", "marksheet", "transcript", "grade card",
                "completion", "achievement", "merit", "certified", "प्रमाण पत्र"
            ),
            mediumTokens = listOf("university", "institute", "board", "signature", "seal", "honors", "cgpa", "gpa")
        ),
        WeightedRule(
            category = DocumentCategory.FORMS_APPLICATIONS,
            strongTokens = listOf(
                "application form", "registration form", "enrollment", "applicant",
                "declaration", "signature of applicant", "form no", "acknowledgement",
                "submission", "passport size photo", "terms and conditions", "consent form"
            ),
            mediumTokens = listOf("fill in", "block letters", "checkbox", "official use", "submitted", "reference")
        ),
        WeightedRule(
            category = DocumentCategory.BOOKS_STUDY,
            strongTokens = listOf(
                "chapter", "theorem", "definition", "exercise", "question", "answer",
                "syllabus", "lecture", "formula", "equation", "textbook", "appendix",
                "bibliography", "figure ", "table ", "quiz", "exam", "homework", "अध्याय"
            ),
            mediumTokens = listOf("page", "section", "proof", "example", "summary", "unit", "module", "study")
        ),
        WeightedRule(
            category = DocumentCategory.WORK_OFFICE,
            strongTokens = listOf(
                "memo", "minutes of meeting", "quarterly", "roadmap", "kpi", "okr",
                "proposal", "contract", "agreement", "nda", "offer letter", "resume",
                "curriculum vitae", "experience", "spreadsheet", "presentation", "slide",
                "confidential", "deliverables", "sprint"
            ),
            mediumTokens = listOf("manager", "department", "project", "deadline", "client", "budget", "team", "report")
        ),
        WeightedRule(
            category = DocumentCategory.SOCIAL_CHATS,
            strongTokens = listOf(
                "whatsapp", "telegram", "instagram", "twitter", "discord", "slack",
                "last seen", "typing...", "message", "reply", "retweet", "followers",
                "following", "liked by", "comments", "direct message", "online"
            ),
            mediumTokens = listOf("yesterday", "today", "am", "pm", "sent", "delivered", "read", "story", "post")
        ),
        WeightedRule(
            category = DocumentCategory.NOTES,
            strongTokens = listOf(
                "todo", "to-do", "notes", "reminder", "checklist", "shopping list",
                "meeting notes", "ideas", "journal", "diary", "memo:", "नोट्स"
            ),
            mediumTokens = listOf("remember", "bullet", "list", "draft", "plan", "goals", "task")
        )
    )

    /**
     * Classifies a media item using OCR text, QR codes, and item metadata.
     * Returns null for ordinary non-document photos so the Documents view stays accurate.
     */
    fun classify(
        item: MediaItem,
        ocrText: String = item.ocrText,
        qrCodes: String = item.qrCodes
    ): DocumentClassificationResult? {
        val cleanOcr = ocrText.trim()
        val lowerOcr = cleanOcr.lowercase()
        val lowerName = item.displayName.lowercase()
        val lowerPath = item.relativePath.lowercase()
        val hasQr = qrCodes.isNotBlank()
        val combinedText = "$lowerOcr $lowerName $lowerPath"

        // Level 1 + 2: Score all semantic rules first (specific document types beat generic screenshot)
        var bestCategory: DocumentCategory? = null
        var bestScore = 0f
        var bestSource = "RULES"

        for (rule in rules) {
            var score = 0f
            var strongHits = 0
            for (token in rule.strongTokens) {
                if (lowerOcr.contains(token)) {
                    score += 3.0f
                    strongHits++
                } else if (lowerName.contains(token) || lowerPath.contains(token)) {
                    score += 2.2f
                    strongHits++
                }
            }
            for (token in rule.mediumTokens) {
                if (lowerOcr.contains(token)) {
                    score += 1.0f
                }
            }
            for (rx in rule.regexHints) {
                if (rx.containsMatchIn(cleanOcr)) {
                    score += 2.5f
                    strongHits++
                }
            }
            if (score > bestScore && (strongHits >= 1 || score >= 3.0f)) {
                bestScore = score
                bestCategory = rule.category
                bestSource = if (cleanOcr.isNotBlank()) "OCR" else "RULES"
            }
        }

        if (bestCategory != null && bestScore >= 2.8f) {
            val confidence = (0.62f + (bestScore / 14f)).coerceIn(0.65f, 0.98f)
            return DocumentClassificationResult(bestCategory, confidence, bestSource)
        }

        // QR / Barcodes explicit signal when no stronger ticket/payment document matched
        if (hasQr || lowerName.contains("qr") || lowerName.contains("barcode")) {
            return DocumentClassificationResult(DocumentCategory.QR_BARCODES, 0.92f, "OCR")
        }

        // Screenshots (high-confidence metadata/folder/filename rule)
        if (item.isScreenshot || lowerPath.contains("screenshot") || lowerName.startsWith("screenshot")) {
            return DocumentClassificationResult(DocumentCategory.SCREENSHOTS, 0.94f, "RULES")
        }

        // Level 3: Lightweight local text-density / document-like fallback scorer
        val wordCount = cleanOcr.split(Regex("\\s+")).count { it.length >= 2 }
        val lineCount = cleanOcr.lines().count { it.trim().length >= 3 }
        val isDocFolder = lowerPath.contains("document") || lowerPath.contains("scan") ||
            lowerPath.contains("camscanner") || lowerPath.contains("office lens") ||
            lowerName.contains("scan") || lowerName.contains("doc")

        if (wordCount >= 18 || (wordCount >= 10 && lineCount >= 4) || isDocFolder) {
            return DocumentClassificationResult(
                category = DocumentCategory.OTHER_DOCUMENTS,
                confidence = if (isDocFolder) 0.78f else 0.70f,
                sourceLevel = "SCORER"
            )
        }

        return null
    }
}
