package app.projectvault.android.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

/** Marks a screen or section title so screen-reader users can jump between titles. */
fun Modifier.screenHeading(): Modifier = semantics { heading() }

/** Makes a screen reader speak this text when it appears or changes (for example an error after a button press). */
fun Modifier.announceWhenShown(): Modifier = semantics { liveRegion = LiveRegionMode.Polite }
