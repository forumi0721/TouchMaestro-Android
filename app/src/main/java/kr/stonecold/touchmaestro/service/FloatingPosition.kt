package kr.stonecold.touchmaestro.service

internal fun clampFloatingPosition(x: Int, y: Int, availableWidth: Int, availableHeight: Int, width: Int, height: Int): Pair<Int, Int> =
    x.coerceIn(0, (availableWidth - width).coerceAtLeast(0)) to y.coerceIn(0, (availableHeight - height).coerceAtLeast(0))
