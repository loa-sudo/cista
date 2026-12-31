package com.cista.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes

val CistaShapes = Shapes(
    extraSmall = RoundedCornerShape(CistaRadii.thumb),
    small = RoundedCornerShape(CistaRadii.thumbPrint),
    medium = RoundedCornerShape(CistaRadii.card),
    large = RoundedCornerShape(CistaRadii.stage),
    extraLarge = RoundedCornerShape(CistaRadii.sheet)
)
