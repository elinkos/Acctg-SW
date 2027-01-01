package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AddCard
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.BakeryDining
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CandlestickChart
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CastForEducation
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DirectionsSubway
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Liquor
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.LunchDining
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Redeem
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material.icons.rounded.Wallet
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.db.AccountType
import java.util.concurrent.ConcurrentHashMap

object CategoryIconMapper {
    val availableIcons: List<Pair<String, ImageVector>> = listOf(
        "restaurant" to Icons.Rounded.Restaurant,
        "lunch_dining" to Icons.Rounded.LunchDining,
        "local_cafe" to Icons.Rounded.LocalCafe,
        "bakery_dining" to Icons.Rounded.BakeryDining,
        "liquor" to Icons.Rounded.Liquor,
        "directions_car" to Icons.Rounded.DirectionsCar,
        "directions_subway" to Icons.Rounded.DirectionsSubway,
        "local_taxi" to Icons.Rounded.LocalTaxi,
        "local_gas_station" to Icons.Rounded.LocalGasStation,
        "flight" to Icons.Rounded.Flight,
        "shopping_bag" to Icons.Rounded.ShoppingBag,
        "shopping_cart" to Icons.Rounded.ShoppingCart,
        "checkroom" to Icons.Rounded.Checkroom,
        "devices" to Icons.Rounded.Devices,
        "home" to Icons.Rounded.Home,
        "apartment" to Icons.Rounded.Apartment,
        "bolt" to Icons.Rounded.Bolt,
        "wifi" to Icons.Rounded.Wifi,
        "movie" to Icons.Rounded.Movie,
        "theaters" to Icons.Rounded.Theaters,
        "sports_esports" to Icons.Rounded.SportsEsports,
        "luggage" to Icons.Rounded.Luggage,
        "local_hospital" to Icons.Rounded.LocalHospital,
        "medication" to Icons.Rounded.Medication,
        "health_and_safety" to Icons.Rounded.HealthAndSafety,
        "school" to Icons.Rounded.School,
        "menu_book" to Icons.AutoMirrored.Rounded.MenuBook,
        "cast_for_education" to Icons.Rounded.CastForEducation,
        "card_giftcard" to Icons.Rounded.CardGiftcard,
        "redeem" to Icons.Rounded.Redeem,
        "favorite" to Icons.Rounded.Favorite,
        "payments" to Icons.Rounded.Payments,
        "account_balance_wallet" to Icons.Rounded.AccountBalanceWallet,
        "schedule" to Icons.Rounded.Schedule,
        "emoji_events" to Icons.Rounded.EmojiEvents,
        "trending_up" to Icons.AutoMirrored.Rounded.TrendingUp,
        "savings" to Icons.Rounded.Savings,
        "candlestick_chart" to Icons.Rounded.CandlestickChart,
        "work" to Icons.Rounded.Work,
        "add_card" to Icons.Rounded.AddCard,
        "receipt_long" to Icons.AutoMirrored.Rounded.ReceiptLong,
        "swap_horiz" to Icons.Rounded.SwapHoriz,
        "category" to Icons.Rounded.Category,
    )

    private val iconMap = availableIcons.toMap()

    fun iconForKey(key: String?): ImageVector = iconMap[key] ?: Icons.Rounded.Category

    fun iconForAccountType(type: String): ImageVector = when (type) {
        AccountType.CASH -> Icons.Rounded.Payments
        AccountType.DEBIT_CARD -> Icons.Rounded.AccountBalance
        AccountType.CREDIT_CARD -> Icons.Rounded.CreditCard
        AccountType.EWALLET -> Icons.Rounded.AccountBalanceWallet
        else -> Icons.Rounded.Wallet
    }

    val presetPaletteHexes = listOf(
        "#1B5E4A", "#E06C4E", "#3B82F6", "#EC4899",
        "#8B5CF6", "#F59E0B", "#10B981", "#0EA5E9",
        "#EF4444", "#15803D", "#0D9488", "#64748B",
    )

    private val colorCache = ConcurrentHashMap<String, Color>()

    fun parseColor(hex: String?, fallback: Color): Color {
        if (hex.isNullOrBlank()) return fallback
        colorCache[hex]?.let { return it }
        return runCatching {
            val parsed = Color(android.graphics.Color.parseColor(hex))
            if (colorCache.size < 64) {
                colorCache[hex] = parsed
            }
            parsed
        }.getOrDefault(fallback)
    }
}
