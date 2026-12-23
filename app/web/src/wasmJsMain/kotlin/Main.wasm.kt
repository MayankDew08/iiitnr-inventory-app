import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.iiitnr.inventoryapp.data.auth.GoogleWebSignInHelper
import com.iiitnr.inventoryapp.di.initKoin
import com.iiitnr.inventoryapp.shared.App
import com.iiitnr.inventoryapp.ui.platform.exportCsvWeb
import com.iiitnr.inventoryapp.ui.platform.pickCsvFileWeb
import com.iiitnr.inventoryapp.ui.theme.AppTheme
import com.iiitnr.inventoryapp.ui.theme.rememberThemeMode
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalWasmJsInterop::class)
private fun reloadAndClearCache() {
    js("caches.keys().then(keys => Promise.all(keys.map(k => caches.delete(k)))).then(() => location.reload(true))")
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    initKoin {}

    val googleSignInHelper = GoogleWebSignInHelper()
    val scope = CoroutineScope(Dispatchers.Default)

    ComposeViewport(document.body!!) {
        AppTheme(themeMode = rememberThemeMode()) {
            App(
                isWeb = true,
                onUpdateAction = { reloadAndClearCache() },
                onGoogleSignInClick = { callback ->
                    scope.launch {
                        val idToken = googleSignInHelper.signIn()
                        callback(idToken)
                    }
                },
                onExportComponentsCsv = { csvContent -> exportCsvWeb("components.csv", csvContent) },
                onExportRequestsCsv = { csvContent -> exportCsvWeb("requests.csv", csvContent) },
                onExportRestockCsv = { csvContent -> exportCsvWeb("restock.csv", csvContent) },
                onImportComponentsCsv = { completion -> pickCsvFileWeb(completion) },
            )
        }
    }
}
