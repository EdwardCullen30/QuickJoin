package com.quickjoin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import java.net.URLEncoder

object TeamsLauncher {

    private const val TEAMS_PACKAGE = "com.microsoft.teams"
    private const val GUEST_NAME = "Swapnil"

    fun launchTeamsMeeting(context: Context, meetingId: String, passcode: String) {
        val encodedPasscode = URLEncoder.encode(passcode, "UTF-8")
        val encodedName = URLEncoder.encode(GUEST_NAME, "UTF-8")

        if (!isTeamsInstalled(context)) {
            openPlayStore(context)
            return
        }

        // Copy passcode to clipboard for easy paste
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Passcode", passcode))

        // Method 1: Try Teams meet URL with meeting ID (works for "Join with ID" meetings)
        val meetUri = Uri.parse(
            "https://teams.microsoft.com/meet/$meetingId?p=$encodedPasscode&anon=true&name=$encodedName"
        )
        val meetIntent = Intent(Intent.ACTION_VIEW, meetUri).apply {
            setPackage(TEAMS_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(meetIntent)
            Toast.makeText(context, "Passcode copied: $passcode", Toast.LENGTH_LONG).show()
            return
        } catch (e: Exception) {
            // Try fallback
        }

        // Method 2: Try msteams protocol with meet path
        val teamsUri = Uri.parse(
            "msteams://l/meet/$meetingId?p=$encodedPasscode&anon=true&name=$encodedName"
        )
        val teamsIntent = Intent(Intent.ACTION_VIEW, teamsUri).apply {
            setPackage(TEAMS_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(teamsIntent)
            Toast.makeText(context, "Passcode copied: $passcode", Toast.LENGTH_LONG).show()
            return
        } catch (e: Exception) {
            // Try fallback
        }

        // Method 3: Open Teams join page in browser (Teams app will intercept)
        val webUri = Uri.parse(
            "https://teams.microsoft.com/meet/$meetingId"
        )
        val webIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(webIntent)
            Toast.makeText(context, "Passcode copied: $passcode", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(context, "Could not open Teams", Toast.LENGTH_SHORT).show()
        }
    }

    private fun isTeamsInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(TEAMS_PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun openPlayStore(context: Context) {
        val playStoreUri = Uri.parse("market://details?id=$TEAMS_PACKAGE")
        val playStoreIntent = Intent(Intent.ACTION_VIEW, playStoreUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(playStoreIntent)
        } catch (e: Exception) {
            // If Play Store app not available, open in browser
            val browserUri = Uri.parse("https://play.google.com/store/apps/details?id=$TEAMS_PACKAGE")
            val browserIntent = Intent(Intent.ACTION_VIEW, browserUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
        }
    }
}
