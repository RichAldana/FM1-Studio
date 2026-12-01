@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.activity

import androidx.activity.result.ActivityResultCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract

abstract class OnBackPressedCallback(enabled: Boolean) {
    var isEnabled: Boolean = enabled
    abstract fun handleOnBackPressed()
}
class OnBackPressedDispatcher {
    fun addCallback(callback: OnBackPressedCallback) {}
}
open class ComponentActivity : android.app.Activity() {
    val onBackPressedDispatcher: OnBackPressedDispatcher = OnBackPressedDispatcher()
    fun <I, O> registerForActivityResult(contract: ActivityResultContract<I, O>, callback: ActivityResultCallback<O>): ActivityResultLauncher<I> =
        throw UnsupportedOperationException()
}
