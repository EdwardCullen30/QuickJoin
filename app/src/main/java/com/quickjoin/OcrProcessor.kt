package com.quickjoin

import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class MeetingCredentials(
    val meetingId: String?,
    val passcode: String?,
    val rawText: String = "" // For debugging
)

class OcrProcessor {

    companion object {
        private const val TAG = "OcrProcessor"

        // MS Teams Meeting ID: can be 9-15+ digits (varies by organization)
        const val MEETING_ID_MIN_LENGTH = 9
        const val MEETING_ID_MAX_LENGTH = 16

        // MS Teams Passcode: typically 6-8 characters (alphanumeric)
        const val PASSCODE_MIN_LENGTH = 6
        const val PASSCODE_MAX_LENGTH = 12
    }

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun processImage(bitmap: Bitmap): MeetingCredentials = withContext(Dispatchers.Default) {
        val text = runOcr(bitmap)
        Log.d(TAG, "OCR Raw Text:\n$text")
        extractCredentials(text)
    }

    private suspend fun runOcr(bitmap: Bitmap): String = suspendCancellableCoroutine { cont ->
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { result ->
                cont.resume(result.text)
            }
            .addOnFailureListener { e ->
                cont.resumeWithException(e)
            }
    }

    private fun extractCredentials(text: String): MeetingCredentials {
        val meetingId = extractMeetingId(text)
        val passcode = extractPasscode(text)

        Log.d(TAG, "Extracted Meeting ID: $meetingId (length: ${meetingId?.length ?: 0})")
        Log.d(TAG, "Extracted Passcode: $passcode (length: ${passcode?.length ?: 0})")

        return MeetingCredentials(meetingId, passcode, text)
    }

    private fun extractMeetingId(text: String): String? {
        // Normalize text: replace common OCR mistakes and normalize spaces
        val normalizedText = text
            .replace('O', '0')  // Common OCR mistake
            .replace('o', '0')
            .replace('l', '1')
            .replace('I', '1')
            .replace('\n', ' ')
            .replace(Regex("""\s+"""), " ")

        Log.d(TAG, "Normalized text for ID extraction: $normalizedText")

        // Patterns to match Meeting ID - ordered by specificity
        // MS Teams IDs can be 9-16 digits, often formatted as "XXX XXX XXX XXX XX" or similar
        val patterns = listOf(
            // "Meeting ID: 443 872 643 205 22" (multiple space-separated groups)
            Regex("""(?i)meeting\s*id[:\s]+([\d\s]{11,20})"""),
            // "Meeting ID: 1234567890123" (no spaces, 9-16 digits)
            Regex("""(?i)meeting\s*id[:\s]+(\d{9,16})"""),
            // "ID: 443 872 643 205 22" or similar
            Regex("""(?i)\bID[:\s]+([\d\s]{11,20})"""),
            // "ID: 1234567890123"
            Regex("""(?i)\bID[:\s]+(\d{9,16})"""),
            // Generic pattern: multiple groups of 2-4 digits separated by spaces
            Regex("""(\d{2,4})\s+(\d{2,4})\s+(\d{2,4})\s+(\d{2,4})\s+(\d{2,4})"""),
            // Generic pattern: 3-4 groups of digits separated by spaces
            Regex("""(\d{3})\s+(\d{3})\s+(\d{3})\s+(\d{2,6})"""),
            Regex("""(\d{3})\s+(\d{3})\s+(\d{3,6})"""),
            // Continuous 9-16 digit number
            Regex("""(?<!\d)(\d{9,16})(?!\d)""")
        )

        for ((index, pattern) in patterns.withIndex()) {
            val match = pattern.find(normalizedText)
            if (match != null) {
                // Extract all digit groups and combine
                val rawMatch = if (match.groupValues.size > 2) {
                    // Multiple capture groups (like the XXX XXX XXXX pattern)
                    match.groupValues.drop(1).joinToString("")
                } else {
                    match.groupValues[1]
                }

                // Remove all non-digits
                val id = rawMatch.replace(Regex("""[^\d]"""), "")

                Log.d(TAG, "Pattern $index matched: '${match.value}' -> cleaned ID: '$id' (length: ${id.length})")

                if (id.length in MEETING_ID_MIN_LENGTH..MEETING_ID_MAX_LENGTH) {
                    return id
                } else {
                    Log.w(TAG, "ID '$id' rejected: length ${id.length} not in $MEETING_ID_MIN_LENGTH..$MEETING_ID_MAX_LENGTH")
                }
            }
        }

        // Last resort: find any sequence of digits that could be a meeting ID
        val allDigitSequences = Regex("""(\d{2,})\s*(\d{2,})?\s*(\d{2,})?\s*(\d{2,})?\s*(\d{2,})?""")
            .findAll(normalizedText)
            .map { match ->
                match.groupValues.drop(1).filter { it.isNotEmpty() }.joinToString("")
            }
            .filter { it.length in MEETING_ID_MIN_LENGTH..MEETING_ID_MAX_LENGTH }
            .toList()

        if (allDigitSequences.isNotEmpty()) {
            Log.d(TAG, "Fallback found sequences: $allDigitSequences")
            return allDigitSequences.first()
        }

        return null
    }

    private fun extractPasscode(text: String): String? {
        val normalizedText = text.replace('\n', ' ').replace(Regex("""\s+"""), " ")

        // Patterns to match Passcode - MS Teams passcodes are typically 6 chars
        val patterns = listOf(
            // "Passcode: abc123" or "Passcode: 123456"
            Regex("""(?i)passcode[:\s]+([A-Za-z0-9]{$PASSCODE_MIN_LENGTH,$PASSCODE_MAX_LENGTH})"""),
            // "Password: abc123"
            Regex("""(?i)password[:\s]+([A-Za-z0-9]{$PASSCODE_MIN_LENGTH,$PASSCODE_MAX_LENGTH})"""),
            // "Pass: abc123"
            Regex("""(?i)\bpass[:\s]+([A-Za-z0-9]{$PASSCODE_MIN_LENGTH,$PASSCODE_MAX_LENGTH})"""),
            // "Code: abc123" (but not "Meeting Code" which might be the ID)
            Regex("""(?i)(?<!meeting\s)code[:\s]+([A-Za-z0-9]{$PASSCODE_MIN_LENGTH,$PASSCODE_MAX_LENGTH})"""),
            // "PIN: 123456"
            Regex("""(?i)\bpin[:\s]+(\d{$PASSCODE_MIN_LENGTH,$PASSCODE_MAX_LENGTH})"""),
            // Standalone 6-digit number after common keywords
            Regex("""(?i)(?:passcode|password|code|pin)[:\s]*(\d{6})""")
        )

        for ((index, pattern) in patterns.withIndex()) {
            val match = pattern.find(normalizedText)
            if (match != null) {
                val passcode = match.groupValues[1]
                Log.d(TAG, "Passcode pattern $index matched: '${match.value}' -> '$passcode'")

                if (passcode.length in PASSCODE_MIN_LENGTH..PASSCODE_MAX_LENGTH) {
                    return passcode
                }
            }
        }
        return null
    }

    fun close() {
        recognizer.close()
    }
}
