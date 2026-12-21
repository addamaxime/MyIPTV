package com.myiptv.tv.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Génère le Baseline Profile (démarrage + navigation à la télécommande sur l'accueil).
 *
 * Lancer : `./gradlew :app:generateReleaseBaselineProfile` avec un émulateur Android TV API 33+
 * (ou un appareil rooté API 28+) connecté. Le profil est copié dans app/src/release/generated/.
 * Pour un résultat représentatif, ajoutez d'abord un compte (le compte de démo d'un build debug
 * ne suffit pas : le profil se génère sur la variante release).
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(
        packageName = TARGET_PACKAGE,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        device.waitForIdle()
        // Parcours typique : accueil → bloc « Chaînes », défilement des groupes puis retour.
        device.pressDPadCenter()
        device.waitForIdle()
        repeat(6) {
            device.pressDPadDown()
            device.waitForIdle()
        }
        repeat(3) {
            device.pressDPadRight()
            device.waitForIdle()
        }
        repeat(6) {
            device.pressDPadUp()
            device.waitForIdle()
        }
    }
}

internal const val TARGET_PACKAGE = "com.myiptv.tv"
