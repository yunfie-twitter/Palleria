package com.yunfie.illustia.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/*
 * Lifecycle-aware collection for the shared screens.
 *
 * The multiplatform lifecycle (resolved through miuix for every target and now declared explicitly)
 * provides `collectAsStateWithLifecycle` for commonMain, so the screens keep the familiar name and
 * get real lifecycle awareness: the upstream flow stops collecting while the host is STOPPED
 * instead of burning CPU in the background. This used to wrap a plain `collectAsState`, which
 * never unsubscribed.
 */

@Composable
fun <T> StateFlow<T>.collectAsStateWithLifecycle(): State<T> = collectAsStateWithLifecycle()

@Composable
fun <T> Flow<T>.collectAsStateWithLifecycle(initialValue: T): State<T> = collectAsStateWithLifecycle(initialValue = initialValue)
