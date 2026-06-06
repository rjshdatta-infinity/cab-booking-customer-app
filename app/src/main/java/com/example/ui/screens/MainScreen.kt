package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RideRepository
import com.example.model.*
import com.example.ui.components.SimulationMap
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    repository: RideRepository,
    modifier: Modifier = Modifier
) {
    val activeRide by repository.currentRide.collectAsState()
    val nearbyDrivers by repository.nearbyDrivers.collectAsState()

    // Core Map state & search UI state
    val userLocation = repository.userHomeCoords
    var pickupQuery by remember { mutableStateOf("My Location (SF Downtown)") }
    var destQuery by remember { mutableStateOf("") }
    var selectedPickup by remember { mutableStateOf<PlaceSpot>(PlaceSpot("SF Downtown", "Downtown, SF, CA", userLocation)) }
    var selectedDest by remember { mutableStateOf<PlaceSpot?>(null) }
    var searchActive by remember { mutableStateOf(false) }
    var selectedVehicleId by remember { mutableStateOf("cab") }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // Compute route options if destination is picked
    val distanceKm = remember(selectedPickup, selectedDest) {
        val dest = selectedDest ?: return@remember 0.0
        val distDegrees = selectedPickup.coords.distanceTo(dest.coords)
        // Convert approx lat long degrees to kilometer (roughly 111km per degree)
        Math.round(distDegrees * 111.0 * 10.0) / 10.0
    }

    Scaffold(
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // -----------------------------------------------------
            // 1. Live Simulated Map Render (Background Layer)
            // -----------------------------------------------------
            SimulationMap(
                userLocation = selectedPickup.coords,
                nearbyDrivers = nearbyDrivers,
                activeRide = activeRide,
                modifier = Modifier.fillMaxSize()
            )

            // -----------------------------------------------------
            // 2. Search & Destination Bar Overlay (Top Layer)
            // -----------------------------------------------------
            if (activeRide == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .align(Alignment.TopCenter)
                ) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(8.dp, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp)
                        ) {
                            // Pickup Field (fixed to mock current spot or customizable)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .background(Color(0xFF24A148), CircleShape)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = pickupQuery,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Divider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(vertical = 10.dp)
                            )

                            // Destination Lookup Input Field
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .background(Color(0xFFDA1E28), RoundedCornerShape(2.dp))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                TextField(
                                    value = destQuery,
                                    onValueChange = {
                                        destQuery = it
                                        searchActive = true
                                    },
                                    placeholder = {
                                        Text(
                                            "Where to?",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    },
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent
                                    ),
                                    textStyle = MaterialTheme.typography.bodyLarge,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = {
                                        if (destQuery.isNotBlank() && selectedDest == null) {
                                            // Fallback: pick a place or search preset matching text
                                            val matchingPreset = PRESET_SPOTS.firstOrNull {
                                                it.name.contains(destQuery, ignoreCase = true) ||
                                                it.address.contains(destQuery, ignoreCase = true)
                                            }
                                            if (matchingPreset != null) {
                                                selectedDest = matchingPreset
                                                destQuery = matchingPreset.name
                                            } else {
                                                // Generate matching random location near user
                                                val latRandom = userLocation.lat + (Math.random() - 0.5) * 0.05
                                                val lngRandom = userLocation.lng + (Math.random() - 0.5) * 0.05
                                                selectedDest = PlaceSpot(destQuery, "Custom Location SF", LatLng(latRandom, lngRandom))
                                            }
                                        }
                                        searchActive = false
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                    }),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("destination_search_input")
                                )

                                if (destQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            destQuery = ""
                                            selectedDest = null
                                            searchActive = false
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear Destination",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // -----------------------------------------------------
                    // Suggestions list
                    // -----------------------------------------------------
                    AnimatedVisibility(
                        visible = searchActive && destQuery.isNotEmpty(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .heightIn(max = 240.dp)
                        ) {
                            val filteredSpots = PRESET_SPOTS.filter {
                                it.name.contains(destQuery, ignoreCase = true) ||
                                it.address.contains(destQuery, ignoreCase = true)
                            }

                            if (filteredSpots.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val randomLat = userLocation.lat + (Math.random() - 0.5) * 0.04
                                            val randomLng = userLocation.lng + (Math.random() - 0.5) * 0.04
                                            selectedDest = PlaceSpot(destQuery, "Customized Location in SF Area", LatLng(randomLat, randomLng))
                                            searchActive = false
                                            focusManager.clearFocus()
                                        }
                                        .padding(16.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.LocationOn,
                                            contentDescription = "Custom location",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = "Set custom destination to \"$destQuery\"",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            } else {
                                LazyColumn {
                                    items(filteredSpots) { spot ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedDest = spot
                                                    destQuery = spot.name
                                                    searchActive = false
                                                    focusManager.clearFocus()
                                                }
                                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                                .testTag("suggestion_item_${spot.name.take(6)}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.LocationOn,
                                                contentDescription = "Location Pin",
                                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = spot.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = spot.address,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Divider(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.padding(horizontal = 10.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // -----------------------------------------------------
            // 3. Vehicle Booking Bottom Sheet Panel (Bottom Layer)
            // -----------------------------------------------------
            if (activeRide == null) {
                AnimatedVisibility(
                    visible = selectedDest != null && !searchActive,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Card(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(16.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 24.dp, start = 16.dp, end = 16.dp)
                        ) {
                            // Centered micro grab bar
                            Box(
                                modifier = Modifier
                                    .size(36.dp, 4.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                    .align(Alignment.CenterHorizontally)
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            // Route Distance & Details title
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Suggested Ride",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "To: ${selectedDest?.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 240.dp)
                                    )
                                }
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                                    ),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "$distanceKm km",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // Vehicle list selections
                            VEHICLE_TYPES.forEach { vehicle ->
                                val fare = remember(distanceKm) {
                                    val f = vehicle.baseFare + (distanceKm * vehicle.ratePerKm)
                                    Math.round(f * 1.0) / 1.0
                                }

                                val isSelected = selectedVehicleId == vehicle.id
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        }
                                    ),
                                    border = if (isSelected) {
                                        BorderStroke(
                                            width = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedVehicleId = vehicle.id }
                                        .padding(vertical = 4.dp)
                                        .testTag("vehicle_selection_${vehicle.id}")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        // Vehicle Icon box placeholder
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .background(
                                                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                                    CircleShape
                                                )
                                        ) {
                                            Text(
                                                text = when (vehicle.iconName) {
                                                    "TukTuk" -> "🛺"
                                                    "Auto" -> "🛺"
                                                    else -> "🚗"
                                                },
                                                fontSize = 22.sp
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(14.dp))

                                        // Specs
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = vehicle.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${vehicle.etaMinutes} mins away • ${vehicle.description}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        // Price
                                        Text(
                                            text = "$${String.format("%.2f", fare)}",
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.End
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(18.dp))

                            // Primary Book Ride action Button
                            val currentVehicle = VEHICLE_TYPES.first { it.id == selectedVehicleId }
                            val currentFare = remember(distanceKm, currentVehicle) {
                                val f = currentVehicle.baseFare + (distanceKm * currentVehicle.ratePerKm)
                                Math.round(f * 1.0) / 1.0
                            }

                            Button(
                                onClick = {
                                    val dest = selectedDest ?: return@Button
                                    repository.bookRide(
                                        pickup = selectedPickup.coords,
                                        pickupAddress = selectedPickup.name,
                                        dest = dest.coords,
                                        destAddress = dest.name,
                                        fare = currentFare,
                                        vehicleType = currentVehicle.name
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("book_ride_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "Confirm Booking (${currentVehicle.name})",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Forward arrow",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // -----------------------------------------------------
            // 4. Live Ride Tracking Overlay (Bottom Sheet Variant)
            // -----------------------------------------------------
            val ride = activeRide
            if (ride != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    Card(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(20.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 24.dp, start = 20.dp, end = 20.dp)
                        ) {
                            // Centered micro grab bar
                            Box(
                                modifier = Modifier
                                    .size(36.dp, 4.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                    .align(Alignment.CenterHorizontally)
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            // Real-time tracking stages visual feedback and headline
                            when (ride.status) {
                                "searching" -> {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = MaterialTheme.colorScheme.primary,
                                            strokeWidth = 4.dp,
                                            modifier = Modifier.size(48.dp)
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Text(
                                            text = "Connecting with nearby drivers...",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = "Matching your position with optimal routes for ${ride.vehicleType}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp)
                                        )
                                    }
                                }

                                else -> {
                                    // Header: Status title and ETA minutes counter
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            val headerTitle = when (ride.status) {
                                                "accepted", "arriving" -> "Driver is arriving"
                                                "arrived" -> "Driver at pickup"
                                                "started" -> "On road to your destination"
                                                "completed" -> "Trip completed!"
                                                else -> "Active Trip"
                                            }
                                            Text(
                                                text = headerTitle,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            val headerDetail = when (ride.status) {
                                                "accepted", "arriving" -> "Pick up at ${ride.pickupAddress.take(30)}..."
                                                "arrived" -> "Please meet driver inside ${ride.pickupAddress.take(20)}..."
                                                "started" -> "Heading to ${ride.destAddress.take(30)}..."
                                                "completed" -> "Thank you for riding with us!"
                                                else -> ""
                                            }
                                            Text(
                                                text = headerDetail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        if (ride.status != "completed") {
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = "${ride.etaMinutes ?: 1}",
                                                    style = MaterialTheme.typography.headlineLarge,
                                                    fontWeight = FontWeight.Black,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = "MIN",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }

                                    Divider(
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        modifier = Modifier.padding(vertical = 12.dp)
                                    )

                                    // Driver Details Dashboard
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 6.dp)
                                    ) {
                                        // Driver symbol profile circle
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(54.dp)
                                                .background(
                                                    MaterialTheme.colorScheme.primaryContainer,
                                                    CircleShape
                                                )
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AccountBox,
                                                contentDescription = "Driver Avatar",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(14.dp))

                                        // Left side details (Driver Name, Vehicle plate)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = ride.driverName ?: "Partner Driver",
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Card(
                                                    colors = CardDefaults.cardColors(
                                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                                    ),
                                                    shape = RoundedCornerShape(4.dp),
                                                    modifier = Modifier.padding(horizontal = 2.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Star,
                                                            contentDescription = "Rating Star",
                                                            tint = Color(0xFFFFB300),
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(2.dp))
                                                        Text(
                                                            text = "${ride.driverRating ?: "4.9"}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = ride.driverVehicle ?: "Assigned Vehicle",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "Fare: $${String.format("%.2f", ride.fare)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }

                                        // Call / Action Buttons
                                        if (ride.status != "completed") {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                IconButton(
                                                    onClick = { /* Simulated Call action */ },
                                                    colors = IconButtonDefaults.iconButtonColors(
                                                        containerColor = Color(0xFF24A148).copy(alpha = 0.15f),
                                                        contentColor = Color(0xFF24A148)
                                                    ),
                                                    modifier = Modifier.size(40.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Phone,
                                                        contentDescription = "Call Driver",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Interactive buttons: Cancel Ride or Done
                            if (ride.status == "completed") {
                                Button(
                                    onClick = {
                                        repository.cancelCurrentRide()
                                        selectedDest = null
                                        destQuery = ""
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("complete_ride_done_button")
                                ) {
                                    Text(
                                        "Back to Home",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        repository.cancelCurrentRide()
                                    },
                                    border = ButtonDefaults.outlinedButtonBorder.copy(
                                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.error)
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("cancel_ride_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Cancel Symbol",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            "Cancel Booking",
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
