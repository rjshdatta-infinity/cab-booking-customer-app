package com.example.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.model.LatLng
import com.example.model.Ride
import kotlin.math.atan2

@Composable
fun SimulationMap(
    userLocation: LatLng,
    nearbyDrivers: List<LatLng>,
    activeRide: Ride?,
    modifier: Modifier = Modifier
) {
    // Zoom and pan state
    var scale by remember { mutableStateOf(2.0f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }

    // Map themes (we will use a premium sleek map reminiscent of high-end transit layers)
    val isDark = true
    val backgroundColor = if (isDark) Color(0xFF13151A) else Color(0xFFF5F4F0)
    val roadColor = if (isDark) Color(0xFF232731) else Color(0xFFE3E1DC)
    val majorRoadColor = if (isDark) Color(0xFF2C3240) else Color(0xFFECEAE4)
    val parkColor = if (isDark) Color(0xFF1B2C21) else Color(0xFFE8F5E9)
    val waterColor = if (isDark) Color(0xFF181F2E) else Color(0xFFE0ECF8)
    val routingLineColor = if (isDark) Color(0xFF00FFCC) else Color(0xFF0F62FE)

    // Pulse animation state for user's pulse and route glowing path
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseScale"
    )

    // Centering setup
    val baseScale = 52000f
    val mapCenterLat = 37.7749
    val mapCenterLng = -122.4194

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    // Zoom limits (1x to 6x zoom)
                    scale = (scale * zoom).coerceIn(0.6f, 5.0f)
                    offsetX += pan.x
                    offsetY += pan.y
                }
            }
    ) {
        // Render Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerOffset = offsetOf(size.width / 2f, size.height / 2f)

            // Function to project world coordinates (LatLng) to screen coordinates
            val project: (LatLng) -> Offset = { latLng ->
                val dx = (latLng.lng - mapCenterLng) * baseScale
                val dy = (mapCenterLat - latLng.lat) * baseScale // latitude decreases upward
                offsetOf(
                    (centerOffset.x + (dx * scale) + offsetX).toFloat(),
                    (centerOffset.y + (dy * scale) + offsetY).toFloat()
                )
            }

            // Function to check if a point is within visible screen bounds with buffer
            val isVisible: (Offset) -> Boolean = { pt ->
                pt.x >= -200f && pt.x <= size.width + 200f && pt.y >= -200f && pt.y <= size.height + 200f
            }

            // 1. Draw Large Water Bodies (SF Bay area on the East, ocean on the West)
            val bayPt1 = project(LatLng(37.8300, -122.3800))
            drawRect(
                color = waterColor,
                topLeft = offsetOf(bayPt1.x.coerceAtLeast(centerOffset.x), 0f),
                size = Size(size.width, size.height)
            )

            // 2. Draw Golden Gate Park block (latitude: 37.7694, longitude: -122.4862)
            val parkTopLeft = project(LatLng(37.7739, -122.5107))
            val parkBottomRight = project(LatLng(37.7649, -122.4582))
            if (parkTopLeft.x < size.width && parkBottomRight.x > 0f) {
                drawRoundRect(
                    color = parkColor,
                    topLeft = parkTopLeft,
                    size = Size(parkBottomRight.x - parkTopLeft.x, parkBottomRight.y - parkTopLeft.y),
                    cornerRadius = CornerRadius(12f, 12f)
                )
            }

            // 3. Draw Presidio Park block
            val presidioTopLeft = project(LatLng(37.8050, -122.4850))
            val presidioBottomRight = project(LatLng(37.7900, -122.4450))
            drawRoundRect(
                color = parkColor,
                topLeft = presidioTopLeft,
                size = Size(presidioBottomRight.x - presidioTopLeft.x, presidioBottomRight.y - presidioTopLeft.y),
                cornerRadius = CornerRadius(12f, 12f)
            )

            // 4. Draw Street Grids
            var gridLat = 37.7100
            while (gridLat <= 37.8200) {
                val start = project(LatLng(gridLat, -122.5200))
                val end = project(LatLng(gridLat, -122.3700))
                if (start.y >= 0 && start.y <= size.height) {
                    drawLine(
                        color = roadColor,
                        start = start,
                        end = end,
                        strokeWidth = (2f * scale).coerceIn(1.5f, 6f),
                        pathEffect = null
                    )
                }
                gridLat += 0.003
            }

            var gridLng = -122.5200
            while (gridLng <= -122.3700) {
                val start = project(LatLng(37.7100, gridLng))
                val end = project(LatLng(37.8200, gridLng))
                if (start.x >= 0 && start.x <= size.width) {
                    drawLine(
                        color = roadColor,
                        start = start,
                        end = end,
                        strokeWidth = (2f * scale).coerceIn(1.5f, 6f),
                        pathEffect = null
                    )
                }
                gridLng += 0.003
            }

            // Draw diagonals representing major boulevards (like Market Street, Mission, Geary)
            val stMarket1 = project(LatLng(37.7500, -122.4500))
            val stMarket2 = project(LatLng(37.7950, -122.3930))
            drawLine(
                color = majorRoadColor,
                start = stMarket1,
                end = stMarket2,
                strokeWidth = (5f * scale).coerceIn(3f, 14f)
            )

            // Van Ness Avenue (runs north-south)
            val stVN1 = project(LatLng(37.7500, -122.4215))
            val stVN2 = project(LatLng(37.8100, -122.4215))
            drawLine(
                color = majorRoadColor,
                start = stVN1,
                end = stVN2,
                strokeWidth = (5f * scale).coerceIn(3f, 14f)
            )

            // Lombard Street (runs east-west)
            val stLombard1 = project(LatLng(37.7990, -122.4500))
            val stLombard2 = project(LatLng(37.7990, -122.4000))
            drawLine(
                color = majorRoadColor,
                start = stLombard1,
                end = stLombard2,
                strokeWidth = (4f * scale).coerceIn(2.5f, 11f)
            )

            // 5. Draw Active Route Line (Path from Pickup to Destination)
            if (activeRide != null) {
                val pickupPt = project(LatLng(activeRide.pickupLat, activeRide.pickupLng))
                val destPt = project(LatLng(activeRide.destLat, activeRide.destLng))

                val routePath = Path().apply {
                    moveTo(pickupPt.x, pickupPt.y)
                    lineTo(pickupPt.x, destPt.y)
                    lineTo(destPt.x, destPt.y)
                }

                // Draw outer thick blueprint route
                drawPath(
                    path = routePath,
                    color = routingLineColor.copy(alpha = 0.35f),
                    style = Stroke(
                        width = (11f * scale).coerceIn(7f, 25f),
                        pathEffect = PathEffect.cornerPathEffect(40f)
                    )
                )

                // Draw inner bright active navigation line
                drawPath(
                    path = routePath,
                    color = routingLineColor,
                    style = Stroke(
                        width = (4f * scale).coerceIn(3f, 12f),
                        pathEffect = PathEffect.cornerPathEffect(40f)
                    )
                )

                // Also draw a dotted route for the driver to reach pickup if arriving
                if (activeRide.status == "arriving" || activeRide.status == "accepted") {
                    val driverLat = activeRide.driverLat
                    val driverLng = activeRide.driverLng
                    if (driverLat != null && driverLng != null) {
                        val driverPt = project(LatLng(driverLat, driverLng))
                        val arrivalPath = Path().apply {
                            moveTo(driverPt.x, driverPt.y)
                            lineTo(pickupPt.x, pickupPt.y)
                        }
                        drawPath(
                            path = arrivalPath,
                            color = Color(0xFFFF9800),
                            style = Stroke(
                                width = (3f * scale).coerceIn(2f, 8f),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)
                            )
                        )
                    }
                }
            }

            // 6. Draw Nearby Available Drivers (moving markers)
            if (activeRide == null || activeRide.status == "completed") {
                for (driverCoords in nearbyDrivers) {
                    val driverPt = project(driverCoords)
                    if (isVisible(driverPt)) {
                        drawDriverMarker(this, driverPt, headingDegrees = 45f, scale)
                    }
                }
            }

            // 7. Draw Active Assigned Driver (if tracked)
            if (activeRide != null && activeRide.status != "completed" && activeRide.status != "searching") {
                val driverLat = activeRide.driverLat
                val driverLng = activeRide.driverLng
                if (driverLat != null && driverLng != null) {
                    val driverPt = project(LatLng(driverLat, driverLng))
                    if (isVisible(driverPt)) {
                        // Compute vehicle heading rotation
                        val targetPt = if (activeRide.status == "accepted" || activeRide.status == "arriving" || activeRide.status == "arrived") {
                            project(LatLng(activeRide.pickupLat, activeRide.pickupLng))
                        } else {
                            project(LatLng(activeRide.destLat, activeRide.destLng))
                        }

                        val headingRad = atan2(targetPt.y - driverPt.y, targetPt.x - driverPt.x)
                        val headingDeg = Math.toDegrees(headingRad.toDouble()).toFloat()

                        drawDriverMarker(
                            drawScope = this,
                            position = driverPt,
                            headingDegrees = headingDeg + 90f,
                            zoomScale = scale,
                            isActive = true,
                            vehicleType = activeRide.vehicleType
                        )
                    }
                }
            }

            // 8. Draw Pins: User Pin, Pickup Pin, Destination Pin
            val userPt = project(userLocation)

            // Base user anchor (only if no active trip or during pickup search)
            if (activeRide == null || activeRide.status == "searching" || activeRide.status == "completed") {
                // Pulsating outer GPS ring
                drawCircle(
                    color = Color(0xFF0F62FE).copy(alpha = 0.22f),
                    radius = (16f * scale * pulseScale).coerceIn(12f, 55f),
                    center = userPt
                )
                // Inner solid target base
                drawCircle(
                    color = Color.White,
                    radius = (8f * scale).coerceIn(6f, 22f),
                    center = userPt
                )
                drawCircle(
                    color = Color(0xFF0F62FE),
                    radius = (5f * scale).coerceIn(4f, 15f),
                    center = userPt
                )
            }

            // Pickup & drop markers during booking
            if (activeRide != null) {
                val pickupPt = project(LatLng(activeRide.pickupLat, activeRide.pickupLng))
                val destPt = project(LatLng(activeRide.destLat, activeRide.destLng))

                // Green Pickup Pin
                drawPinMarker(
                    drawScope = this,
                    position = pickupPt,
                    color = Color(0xFF24A148),
                    label = "A",
                    zoomScale = scale
                )

                // Red Drop Pin
                drawPinMarker(
                    drawScope = this,
                    position = destPt,
                    color = Color(0xFFDA1E28),
                    label = "B",
                    zoomScale = scale
                )
            }
        }

        // Overlay Navigation controls (Pinch to zoom hint / Reset buttons)
        Card(
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
            ),
            modifier = Modifier
                .padding(16.dp)
                .align(Alignment.TopEnd)
        ) {
            Box(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = "Zoom: ${String.format("%.1f", scale)}x",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/**
 * Draw a clean driver car visual silhouette (rotating on heading)
 */
private fun drawDriverMarker(
    drawScope: DrawScope,
    position: Offset,
    headingDegrees: Float,
    zoomScale: Float,
    isActive: Boolean = false,
    vehicleType: String = "Cab"
) {
    val sizePx = (if (isActive) 17f else 11f) * zoomScale.coerceIn(0.8f, 2.5f)
    val carColor = if (isActive) {
        when (vehicleType.lowercase()) {
            "tuktuk" -> Color(0xFF107C41) // Green TukTuk
            "auto" -> Color(0xFFF2C94C) // Yellow Auto
            else -> Color(0xFF0F62FE)   // Blue Cab
        }
    } else {
        Color(0xFF8D8D8D) // generic grey for system cars
    }

    drawScope.rotate(degrees = headingDegrees, pivot = position) {
        // Draw car shape on canvas
        // Glowing halo for active driver
        if (isActive) {
            drawCircle(
                color = carColor.copy(alpha = 0.25f),
                radius = sizePx * 1.6f,
                center = position
            )
        }

        // Vehicle rectangle base
        val w = sizePx * 0.7f
        val h = sizePx * 1.3f
        drawRoundRect(
            color = carColor,
            topLeft = offsetOf(position.x - w / 2f, position.y - h / 2f),
            size = Size(w, h),
            cornerRadius = CornerRadius(w * 0.25f, w * 0.25f)
        )

        // Draw windshield glass
        drawRoundRect(
            color = Color.White.copy(alpha = 0.85f),
            topLeft = offsetOf(position.x - w / 3f, position.y - h / 3f),
            size = Size(w * (2/3f), h * 0.25f),
            cornerRadius = CornerRadius(2f, 2f)
        )

        // Headlights
        drawCircle(
            color = Color(0xFFFFF275),
            radius = w * 0.15f,
            center = offsetOf(position.x - w / 3f, position.y - h / 2f)
        )
        drawCircle(
            color = Color(0xFFFFF275),
            radius = w * 0.15f,
            center = offsetOf(position.x + w / 3f, position.y - h / 2f)
        )
    }
}

/**
 * Draw an elegant, distinct map pin marker with lettering
 */
private fun drawPinMarker(
    drawScope: DrawScope,
    position: Offset,
    color: Color,
    label: String,
    zoomScale: Float
) {
    val baseRadius = (11f * zoomScale).coerceIn(8f, 28f)
    val pinHeight = baseRadius * 1.4f

    val path = Path().apply {
        moveTo(position.x, position.y)
        lineTo(position.x - baseRadius, position.y - pinHeight)
        quadraticTo(
            position.x - baseRadius, position.y - pinHeight - baseRadius,
            position.x, position.y - pinHeight - baseRadius * 2
        )
        quadraticTo(
            position.x + baseRadius, position.y - pinHeight - baseRadius * 2,
            position.x + baseRadius, position.y - pinHeight
        )
        close()
    }

    // Outer shade
    drawScope.drawCircle(
        color = Color.Black.copy(alpha = 0.25f),
        radius = baseRadius * 0.5f,
        center = offsetOf(position.x, position.y)
    )

    // Solid pin body
    drawScope.drawPath(path = path, color = color)

    // Inner core white display
    drawScope.drawCircle(
        color = Color.White,
        radius = baseRadius * 0.62f,
        center = offsetOf(position.x, position.y - pinHeight)
    )

    // Text representation inside pin (A or B)
    drawScope.drawCircle(
        color = color,
        radius = baseRadius * 0.45f,
        center = offsetOf(position.x, position.y - pinHeight)
    )
}

/**
 * Private helper to create a Compose Offset. Avoids class name vs factory function import ambiguities.
 */
private fun offsetOf(x: Float, y: Float): Offset {
    return Offset(x, y)
}
