package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.LatLng
import com.example.model.Ride
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class RideRepository(private val context: Context) {

    private val tag = "RideRepository"
    private var firestore: FirebaseFirestore? = null
    private val repositoryScope = CoroutineScope(Dispatchers.Default)

    // Current active ride
    private val _currentRide = MutableStateFlow<Ride?>(null)
    val currentRide: StateFlow<Ride?> = _currentRide.asStateFlow()

    // Nearby available drivers
    private val _nearbyDrivers = MutableStateFlow<List<LatLng>>(emptyList())
    val nearbyDrivers: StateFlow<List<LatLng>> = _nearbyDrivers.asStateFlow()

    private var activeRideJob: Job? = null
    private var nearbyDriversJob: Job? = null
    private var firestoreListener: ListenerRegistration? = null
    private var activeDocumentRef: DocumentReference? = null

    // Reference home coordinate for user's starting point (Downtown SF)
    val userHomeCoords = LatLng(37.7749, -122.4194)

    init {
        setupFirebase()
        startNearbyDriversSimulation()
    }

    private fun setupFirebase() {
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                val googleAppIdId = context.resources.getIdentifier("google_app_id", "string", context.packageName)
                if (googleAppIdId != 0) {
                    FirebaseApp.initializeApp(context)
                    Log.d(tag, "Firebase initialized via detected google-services.json.")
                } else {
                    // Fallback to custom programmatic options so Firestore is always fully initialized & usable
                    Log.i(tag, "No google-services.json detected. Initializing programmatically for offline Firestore tracking.")
                    val options = FirebaseOptions.Builder()
                        .setApplicationId("1:514751209995:android:a475120fcba24fe6a94112")
                        .setApiKey("AIzaSyB-mock-api-key-for-local-ride-tracking")
                        .setProjectId("ride-booking-mock")
                        .build()
                    FirebaseApp.initializeApp(context, options)
                }
            }
            firestore = FirebaseFirestore.getInstance()
            Log.d(tag, "Firestore initialized successfully.")
        } catch (e: Exception) {
            Log.e(tag, "Firebase initialization failed: ${e.message}. Using robust offline simulations.", e)
        }
    }

    /**
     * Start brownian motion simulation for 5 nearby drivers around the user home coords
     */
    private fun startNearbyDriversSimulation() {
        nearbyDriversJob?.cancel()
        nearbyDriversJob = repositoryScope.launch {
            // Generate 5 random driver coordinates around San Francisco
            val drivers = MutableList(5) {
                LatLng(
                    userHomeCoords.lat + (Random.nextDouble() - 0.5) * 0.012,
                    userHomeCoords.lng + (Random.nextDouble() - 0.5) * 0.012
                )
            }
            _nearbyDrivers.value = drivers

            while (true) {
                delay(3000)
                // Avoid moving active driver during ride
                val ride = _currentRide.value
                val hasActiveRide = ride != null && ride.status != "completed"

                for (i in drivers.indices) {
                    // Slight random walk offsets
                    val deltaLat = (Random.nextDouble() - 0.5) * 0.0006
                    val deltaLng = (Random.nextDouble() - 0.5) * 0.0006
                    drivers[i] = LatLng(drivers[i].lat + deltaLat, drivers[i].lng + deltaLng)
                }

                // If in tracking mode, remove the active driver from the standard roster
                if (hasActiveRide && ride?.driverLat != null && ride.driverLng != null) {
                    _nearbyDrivers.value = drivers.take(4) // active driver is shown separately
                } else {
                    _nearbyDrivers.value = drivers
                }
            }
        }
    }

    /**
     * Books a ride. Writes to Firestore (if available) and spins up an authentic automated simulation response
     */
    fun bookRide(
        pickup: LatLng,
        pickupAddress: String,
        dest: LatLng,
        destAddress: String,
        fare: Double,
        vehicleType: String
    ) {
        // Cancel first
        cancelCurrentRide()

        val rideId = UUID.randomUUID().toString()
        val initialRide = Ride(
            id = rideId,
            status = "searching",
            pickupLat = pickup.lat,
            pickupLng = pickup.lng,
            pickupAddress = pickupAddress,
            destLat = dest.lat,
            destLng = dest.lng,
            destAddress = destAddress,
            fare = fare,
            vehicleType = vehicleType
        )

        _currentRide.value = initialRide

        // Try writing to Firestore
        val fs = firestore
        if (fs != null) {
            try {
                val docRef = fs.collection("rides").document(rideId)
                activeDocumentRef = docRef

                val docData = hashMapOf(
                    "id" to rideId,
                    "status" to "searching",
                    "pickupLat" to pickup.lat,
                    "pickupLng" to pickup.lng,
                    "pickupAddress" to pickupAddress,
                    "destLat" to dest.lat,
                    "destLng" to dest.lng,
                    "destAddress" to destAddress,
                    "fare" to fare,
                    "vehicleType" to vehicleType,
                    "timestamp" to System.currentTimeMillis()
                )

                docRef.set(docData)
                    .addOnSuccessListener {
                        Log.d(tag, "Ride successfully stored in Firestore.")
                        setupFirestoreListener(docRef)
                    }
                    .addOnFailureListener { error ->
                        Log.w(tag, "Firestore write failed: ${error.message}, continuing with offline channel.")
                    }
            } catch (e: Exception) {
                Log.w(tag, "Firestore exception: ${e.message}, executing mock session.")
            }
        }

        // Spin up the smart simulation thread that acts as our driver.
        startDriverSimulation(initialRide)
    }

    /**
     * Sets up Firestore snapshot listener to detect status changes
     */
    private fun setupFirestoreListener(docRef: DocumentReference) {
        firestoreListener?.remove()
        firestoreListener = docRef.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(tag, "Firestore listen failed: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot != null && snapshot.exists()) {
                val status = snapshot.getString("status") ?: "searching"
                val driverName = snapshot.getString("driverName")
                val driverVehicle = snapshot.getString("driverVehicle")
                val driverPhone = snapshot.getString("driverPhone")
                val driverRating = snapshot.getDouble("driverRating")?.toFloat()
                val driverLat = snapshot.getDouble("driverLat")
                val driverLng = snapshot.getDouble("driverLng")
                val etaMinutes = snapshot.getLong("etaMinutes")?.toInt()

                Log.d(tag, "Firestore update: status=$status, eta=$etaMinutes")

                // Update local state if it matches our active ride
                val ride = _currentRide.value
                if (ride != null && ride.id == snapshot.id) {
                    _currentRide.value = ride.copy(
                        status = status,
                        driverName = driverName ?: ride.driverName,
                        driverVehicle = driverVehicle ?: ride.driverVehicle,
                        driverPhone = driverPhone ?: ride.driverPhone,
                        driverRating = driverRating ?: ride.driverRating,
                        driverLat = driverLat ?: ride.driverLat,
                        driverLng = driverLng ?: ride.driverLng,
                        etaMinutes = etaMinutes ?: ride.etaMinutes
                    )
                }
            }
        }
    }

    /**
     * Programmatically drives the driver car from their initial position, to pickup, and then to destination.
     * Keeps Firestore in perfect sync (if active).
     */
    private fun startDriverSimulation(startedRide: Ride) {
        activeRideJob?.cancel()
        activeRideJob = repositoryScope.launch {
            // STEP 1: Search Simulation
            delay(4000)

            // Select driver assets based on vehicle category
            val driverName = listOf("Alex", "Carlos", "Sarah", "Priya", "Michael", "Elena").random()
            val rating = 4.7f + Random.nextFloat() * 0.3f
            val phone = "+1 (555) " + List(4) { Random.nextInt(0, 10) }.joinToString("") + "-" + List(3) { Random.nextInt(0, 10) }.joinToString("")
            val vehicle = when (startedRide.vehicleType.lowercase()) {
                "tuktuk" -> listOf("Bright Yellow Bajaj RE TukTuk", "Green Piaggio Ape TukTuk", "Red TVS King Deluxe").random()
                "auto" -> listOf("Eco Green Piaggio Ape", "Classic Yellow Bajaj RE", "E-Rickshaw Smart").random()
                else -> listOf("Silver Tesla Model 3", "White Toyota Prius", "Black Honda Accord").random()
            }

            // Driver starts about ~1.2 km away
            val startLat = startedRide.pickupLat + (Random.nextDouble() - 0.5) * 0.009
            val startLng = startedRide.pickupLng + (Random.nextDouble() - 0.5) * 0.009

            var updatedRide = startedRide.copy(
                status = "accepted",
                driverId = "drv_" + UUID.randomUUID().toString().take(6),
                driverName = driverName,
                driverVehicle = vehicle,
                driverPhone = phone,
                driverRating = String.format("%.1f", rating).toFloat(),
                driverLat = startLat,
                driverLng = startLng,
                etaMinutes = 4
            )
            updateRideState(updatedRide)

            // STEP 2: Driver Arriving (Movement to Pickup)
            delay(3000)
            updatedRide = updatedRide.copy(status = "arriving")
            updateRideState(updatedRide)

            val pickupTarget = LatLng(startedRide.pickupLat, startedRide.pickupLng)
            var currentPos = LatLng(startLat, startLng)
            val stepsToPickup = 10

            for (step in 1..stepsToPickup) {
                delay(1500)
                val fraction = step.toDouble() / stepsToPickup
                val lat = startLat + (pickupTarget.lat - startLat) * fraction
                val lng = startLng + (pickupTarget.lng - startLng) * fraction
                currentPos = LatLng(lat, lng)

                val remainingEta = ((1.0 - fraction) * 4).toInt().coerceAtLeast(1)

                updatedRide = updatedRide.copy(
                    driverLat = currentPos.lat,
                    driverLng = currentPos.lng,
                    etaMinutes = remainingEta
                )
                updateRideState(updatedRide)
            }

            // STEP 3: Driver Arrived at Pickup Point
            updatedRide = updatedRide.copy(status = "arrived", etaMinutes = 0)
            updateRideState(updatedRide)
            delay(4000) // passenger getting into car

            // STEP 4: Ride Started (Movement to Destination)
            updatedRide = updatedRide.copy(status = "started", etaMinutes = 8)
            updateRideState(updatedRide)

            val destTarget = LatLng(startedRide.destLat, startedRide.destLng)
            val startRidePos = currentPos
            val stepsToDest = 15

            for (step in 1..stepsToDest) {
                delay(1800)
                val fraction = step.toDouble() / stepsToDest
                val lat = startRidePos.lat + (destTarget.lat - startRidePos.lat) * fraction
                val lng = startRidePos.lng + (destTarget.lng - startRidePos.lng) * fraction
                currentPos = LatLng(lat, lng)

                val remainingEta = ((1.0 - fraction) * 8).toInt().coerceAtLeast(1)

                updatedRide = updatedRide.copy(
                    driverLat = currentPos.lat,
                    driverLng = currentPos.lng,
                    etaMinutes = remainingEta
                )
                updateRideState(updatedRide)
            }

            // STEP 5: Arrived at Destination / Complete
            delay(1000)
            updatedRide = updatedRide.copy(status = "completed", etaMinutes = 0)
            updateRideState(updatedRide)
        }
    }

    /**
     * Publishes ride updates both to standard Compose Flows and Firestore documents
     */
    private suspend fun updateRideState(ride: Ride) {
        _currentRide.value = ride
        val ref = activeDocumentRef
        if (ref != null) {
            try {
                ref.update(
                    mapOf(
                        "status" to ride.status,
                        "driverId" to ride.driverId,
                        "driverName" to ride.driverName,
                        "driverVehicle" to ride.driverVehicle,
                        "driverPhone" to ride.driverPhone,
                        "driverRating" to ride.driverRating,
                        "driverLat" to ride.driverLat,
                        "driverLng" to ride.driverLng,
                        "etaMinutes" to ride.etaMinutes
                    )
                ).addOnFailureListener { error ->
                    Log.w(tag, "Failed to update Firestore document: ${error.message}")
                }
            } catch (e: Exception) {
                Log.w(tag, "Firestore sync error: ${e.message}")
            }
        }
    }

    /**
     * Abort active ride
     */
    fun cancelCurrentRide() {
        activeRideJob?.cancel()
        firestoreListener?.remove()
        firestoreListener = null

        val ride = _currentRide.value
        if (ride != null && ride.status != "completed") {
            val ref = activeDocumentRef
            if (ref != null) {
                repositoryScope.launch {
                    try {
                        ref.update("status", "cancelled")
                    } catch (e: Exception) {
                        Log.w(tag, "Cancel upload failed: ${e.message}")
                    }
                }
            }
        }

        activeDocumentRef = null
        _currentRide.value = null
    }
}
