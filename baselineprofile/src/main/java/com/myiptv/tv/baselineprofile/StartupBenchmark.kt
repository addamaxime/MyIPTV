package com.myiptv.tv.baselineprofile

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Mesures : démarrage à froid (objectif < 2 s jusqu'à l'accueil) et fluidité du défilement.
 * Lancer : `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest`.
 * Comparer `startupNoProfile` et `startupWithProfile` pour vérifier le gain du Baseline Profile.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class StartupBenchmark {

    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun startupNoProfile() = startup(CompilationMode.None())

    @Test
    fun startupWithProfile() = startup(CompilationMode.Partial())

    @Test
    fun scrollHome() = rule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        setupBlock = {
            pressHome()
            startActivityAndWait()
            // Accueil → bloc « Chaînes » (focalisé par défaut) : la liste des groupes à faire défiler.
            device.pressDPadCenter()
            device.waitForIdle()
        },
    ) {
        repeat(10) {
            device.pressDPadDown()
            device.waitForIdle()
        }
        repeat(10) {
            device.pressDPadUp()
            device.waitForIdle()
        }
    }

    private fun startup(mode: CompilationMode) = rule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = mode,
        iterations = 8,
        startupMode = StartupMode.COLD,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait()
    }
}
