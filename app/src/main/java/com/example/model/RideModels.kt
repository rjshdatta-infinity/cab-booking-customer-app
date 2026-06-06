package com.example.model

data class LatLng(val lat: Double, val lng: Double) {
    // Helper to compute simple direct distance
    fun distanceTo(other: LatLng): Double {
        val dLat = this.lat - other.lat
        val dLng = this.lng - other.lng
        return Math.sqrt(dLat * dLat + dLng * dLng)
    }
}

data class Ride(
    val id: String = "",
    val status: String = "searching", // "searching", "accepted", "arriving", "arrived", "started", "completed"
    val pickupLat: Double = 0.0,
    val pickupLng: Double = 0.0,
    val pickupAddress: String = "",
    val destLat: Double = 0.0,
    val destLng: Double = 0.0,
    val destAddress: String = "",
    val driverId: String? = null,
    val driverName: String? = null,
    val driverVehicle: String? = null,
    val driverPhone: String? = null,
    val driverLat: Double? = null,
    val driverLng: Double? = null,
    val driverRating: Float? = null,
    val etaMinutes: Int? = null,
    val fare: Double = 0.0,
    val vehicleType: String = "Cab",
    val timestamp: Long = System.currentTimeMillis()
)

data class VehicleType(
    val id: String,
    val name: String,
    val baseFare: Double,
    val ratePerKm: Double,
    val etaMinutes: Int,
    val description: String,
    val iconName: String // "TukTuk", "Auto", "Cab"
)

data class PlaceSpot(
    val name: String,
    val address: String,
    val coords: LatLng
)

val PRESET_SPOTS = listOf(
    PlaceSpot("San Francisco International Airport (SFO)", "Highway 101, San Francisco, CA", LatLng(37.6213, -122.3790)),
    PlaceSpot("Golden Gate Park", "JFK Drive, San Francisco, CA", LatLng(37.7694, -122.4862)),
    PlaceSpot("Salesforce Tower", "415 Mission St, San Francisco, CA", LatLng(37.7897, -122.3972)),
    PlaceSpot("Fisherman's Wharf", "Jefferson St, San Francisco, CA", LatLng(37.8080, -122.4177)),
    PlaceSpot("Union Square", "333 Post St, San Francisco, CA", LatLng(37.7876, -122.4075)),
    PlaceSpot("Stanford University", "450 Serra Mall, Stanford, CA", LatLng(37.4275, -122.1697)),
    PlaceSpot("Ferry Building", "The Embarcadero, San Francisco, CA", LatLng(37.7955, -122.3937)),
    PlaceSpot("Ocean Beach", "Great Highway, San Francisco, CA", LatLng(37.7594, -122.5107))
)

val VEHICLE_TYPES = listOf(
    VehicleType("tuktuk", "Pocket TukTuk", 30.0, 10.0, 2, "Super pocket-friendly open-air TukTuk", "TukTuk"),
    VehicleType("auto", "Eco Auto", 70.0, 18.0, 4, "Open-air 3-wheeler experience", "Auto"),
    VehicleType("cab", "Prime Sedan", 110.0, 25.0, 3, "Comfortable air-conditioned cabs", "Cab")
)
