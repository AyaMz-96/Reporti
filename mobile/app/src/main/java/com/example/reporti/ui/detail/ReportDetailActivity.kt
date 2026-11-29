package com.example.reporti.ui.detail

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.reporti.data.ApiClient
import com.example.reporti.data.ReportResponse
import com.example.reporti.data.toUserMessage
import com.example.reporti.ui.priorityColor
import com.example.reporti.ui.statusColor
import com.example.reporti.ui.theme.ReportiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ReportDetailActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // L'identifiant du signalement arrive comme extra de l'Intent
        val reportId = intent.getLongExtra(EXTRA_REPORT_ID, -1L)

        setContent {
            ReportiTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    ReportDetailScreen(reportId = reportId, onBack = { finish() })
                }
            }
        }
    }

    companion object {
        const val EXTRA_REPORT_ID = "report_id"

        /** Intent explicite : cible directement ReportDetailActivity. */
        fun createIntent(context: Context, reportId: Long): Intent =
            Intent(context, ReportDetailActivity::class.java)
                .putExtra(EXTRA_REPORT_ID, reportId)
    }
}

data class ReportDetailUiState(
    val report: ReportResponse? = null,
    val categoryName: String = "",
    val sectorName: String = "",
    val loading: Boolean = true,
    val error: String? = null,
)

class ReportDetailViewModel : ViewModel() {
    private val api = ApiClient.api
    private val _state = MutableStateFlow(ReportDetailUiState())
    val state = _state.asStateFlow()

    fun load(reportId: Long) {
        if (reportId <= 0) {
            _state.update { it.copy(loading = false, error = "Signalement introuvable.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val report = api.getReport(reportId)
                val categories = api.getCategories()
                val sectors = api.getSectors()
                _state.update {
                    it.copy(
                        report = report,
                        categoryName = categories.firstOrNull { c -> c.id == report.categoryId }?.name
                            ?: "#${report.categoryId}",
                        sectorName = sectors.firstOrNull { s -> s.id == report.sectorId }?.name
                            ?: "#${report.sectorId}",
                        loading = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage()) }
            }
        }
    }
}

@Composable
fun ReportDetailScreen(
    reportId: Long,
    onBack: () -> Unit,
    vm: ReportDetailViewModel = viewModel(),
) {
    val s = vm.state.collectAsState().value
    LaunchedEffect(reportId) { vm.load(reportId) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text("← Retour") }

        val report = s.report
        when {
            s.loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            s.error != null -> {
                Text(s.error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { vm.load(reportId) }) { Text("Réessayer") }
            }
            report != null -> ReportContent(report, s.categoryName, s.sectorName)
        }
    }
}

@Composable
private fun ReportContent(r: ReportResponse, categoryName: String, sectorName: String) {
    Text("Signalement #${r.id}", fontSize = 13.sp, color = Color.Gray)
    Text(r.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            r.status.replace('_', ' '),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = statusColor(r.status),
        )
        Text("  •  ", color = Color.Gray)
        Text(
            r.priority,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = priorityColor(r.priority),
        )
    }

    Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Catégorie : $categoryName", fontSize = 14.sp)
            Text("Secteur : $sectorName", fontSize = 14.sp)
            Text("Date : ${r.createdAt.take(10)}", fontSize = 14.sp)
            Text("Position : ${r.latitude}, ${r.longitude}", fontSize = 14.sp)
            if (r.mediaUrls.isNotEmpty()) {
                Text("Fichiers joints : ${r.mediaUrls.size}", fontSize = 14.sp)
            }
        }
    }

    Text("Description", fontWeight = FontWeight.SemiBold)
    Text(r.description, fontSize = 14.sp)
}