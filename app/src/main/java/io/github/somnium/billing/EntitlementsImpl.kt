package io.github.somnium.billing

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * No store and no billing library: every product is granted from the start.
 * The interface is kept so Access and the UI read exactly as they did before,
 * and so a future distribution can swap a real implementation back in.
 */
object EntitlementsImpl : Entitlements {

    private val _owned = MutableStateFlow(Entitlements.ALL_PRODUCTS.toSet())
    override val owned: StateFlow<Set<String>> = _owned

    private val _prices = MutableStateFlow(emptyMap<String, String>())
    override val prices: StateFlow<Map<String, String>> = _prices

    override fun connect(context: Context) {
        _owned.value = Entitlements.ALL_PRODUCTS.toSet()
    }

    override fun purchase(activity: Activity, productId: String, onResult: (PurchaseResult) -> Unit) {
        onResult(PurchaseResult.OWNED)
    }

    override fun refresh() {
        _owned.value = Entitlements.ALL_PRODUCTS.toSet()
    }

    override fun release() {}
}