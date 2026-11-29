package com.example.reporti.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.reporti.R
import com.example.reporti.data.AuthUser
import com.example.reporti.data.AuthViewModel
import com.example.reporti.data.PublicCommentDto
import com.example.reporti.data.ReportRepository
import com.example.reporti.data.ReportResponse
import com.example.reporti.data.toUserMessage
import com.example.reporti.ui.notifications.NotificationHelper
import com.example.reporti.ui.priorityColor
import com.example.reporti.ui.statusColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val STATUSES = listOf("RECEIVED", "IN_PROGRESS", "RESOLVED", "REJECTED")
private val PRIORITIES = listOf("URGENT", "NORMAL", "LOW")
private const val MAX_REASON = 1000

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: HomeViewModel,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 0.dp,
    userRole: String = "citizen",
    highlightReportId: Long? = null,
    onReportHandled: () -> Unit = {},
    authVm: AuthViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    val results = state.filtered
    val canDispute = userRole == "citizen" || userRole == "admin"
    val context = LocalContext.current

    var filtersExpanded by remember { mutableStateOf(false) }
    var activeCommentReport by remember { mutableStateOf<ReportResponse?>(null) }
    var disputeTarget by remember { mutableStateOf<ReportResponse?>(null) }
    var detailTarget by remember { mutableStateOf<ReportResponse?>(null) }
    var reason by remember { mutableStateOf("") }
    var pendingDisputeId by remember { mutableStateOf<Long?>(null) }
    var handledHighlightId by remember { mutableStateOf<Long?>(null) }

    // Reload every time the tab is opened
    LaunchedEffect(Unit) { vm.load() }

    // Open the detail dialog once if an id is passed by Intent/notification
    LaunchedEffect(highlightReportId, state.reports) {
        if (highlightReportId != null &&
            highlightReportId != handledHighlightId &&
            state.reports.isNotEmpty()
        ) {
            val found = state.reports.firstOrNull { it.id == highlightReportId }
            if (found != null) {
                detailTarget = found
                handledHighlightId = highlightReportId
            }
        }
    }

    // Send the reopen notification only once the dispute succeeded
    LaunchedEffect(state.disputeMessage) {
        val id = pendingDisputeId
        if (state.disputeMessage != null && id != null) {
            NotificationHelper.sendReopenNotification(
                context = context,
                reportId = id,
                title = "Réouverture du signalement #$id",
                message = "Votre contestation a été enregistrée. Le signalement a été rouvert."
            )
            pendingDisputeId = null
        }
    }
    LaunchedEffect(state.disputeError) {
        if (state.disputeError != null) pendingDisputeId = null
    }

    // Banner disappears after 3 seconds
    LaunchedEffect(state.disputeMessage, state.disputeError) {
        if (state.disputeMessage != null || state.disputeError != null) {
            delay(3000)
            vm.clearDisputeFeedback()
        }
    }

    val activeFilterCount = (if (state.categoryId != null) 1 else 0) +
            (if (state.status != null) 1 else 0) +
            (if (state.priority != null) 1 else 0)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp)
    ) {
        Text("Reports Feed", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = state.query,
            onValueChange = vm::onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search by title or description") },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = "Search",
                    modifier = Modifier.size(22.dp)
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )

        Spacer(Modifier.height(4.dp))

        // Toggle Row (Count & Filters button)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${results.size} report(s)", fontSize = 12.sp, color = Color.Gray)

            TextButton(
                onClick = { filtersExpanded = !filtersExpanded },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (activeFilterCount > 0) "Filters ($activeFilterCount)" else "Filters",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (filtersExpanded) "▲" else "▼",
                    fontSize = 11.sp,
                    color = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Collapsible Filters section
        AnimatedVisibility(
            visible = filtersExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.categories, key = { it.id }) { c ->
                        FilterChip(
                            selected = state.categoryId == c.id,
                            onClick = { vm.onCategoryChange(if (state.categoryId == c.id) null else c.id) },
                            label = { Text(c.name) }
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(STATUSES) { s ->
                        FilterChip(
                            selected = state.status == s,
                            onClick = { vm.onStatusChange(if (state.status == s) null else s) },
                            label = { Text(s.replace('_', ' ')) }
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PRIORITIES) { p ->
                        FilterChip(
                            selected = state.priority == p,
                            onClick = { vm.onPriorityChange(if (state.priority == p) null else p) },
                            label = { Text(p) }
                        )
                    }
                    item {
                        TextButton(onClick = { vm.reset() }) { Text("Reset") }
                    }
                }
            }
        }

        state.error?.let {
            Text("Error: $it", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            TextButton(onClick = { vm.load() }) { Text("Retry") }
        }

        state.disputeMessage?.let { msg ->
            FeedbackBanner(
                message = msg,
                isError = false,
                onDismiss = { vm.clearDisputeFeedback() }
            )
        }
        state.disputeError?.let { err ->
            FeedbackBanner(
                message = err,
                isError = true,
                onDismiss = { vm.clearDisputeFeedback() }
            )
        }

        if (state.loading && state.reports.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (results.isEmpty() && state.error == null) {
            Text("No reports match your search.", color = Color.Gray, modifier = Modifier.padding(top = 16.dp))
        }

        val bottomPadding = if (bottomContentPadding > 0.dp) bottomContentPadding else 120.dp
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding)
        ) {
            items(results, key = { it.id }) { report ->
                ReportCard(
                    r = report,
                    categoryName = state.categoryName(report.categoryId),
                    showDisputeButton = canDispute,
                    onClick = { detailTarget = report },
                    onOpenComments = { activeCommentReport = report },
                    onDispute = {
                        vm.clearDisputeFeedback()
                        reason = ""
                        disputeTarget = report
                    },
                )
            }
        }
    }

    // Modal BottomSheet for Comments
    activeCommentReport?.let { report ->
        CommentsBottomSheet(
            report = report,
            currentUser = authVm.state.user,
            onDismiss = { activeCommentReport = null }
        )
    }

    // Report detail dialog (also opened directly from a notification Intent)
    detailTarget?.let { report ->
        AlertDialog(
            onDismissRequest = {
                detailTarget = null
                onReportHandled()
            },
            title = { Text("Signalement #${report.id}") },
            text = {
                Column {
                    Text(report.title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            report.status.replace('_', ' '),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColor(report.status)
                        )
                        Text("  •  ", fontSize = 13.sp, color = Color.Gray)
                        Text(
                            report.priority,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = priorityColor(report.priority)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(report.description, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Catégorie : ${state.categoryName(report.categoryId)}",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                    Text(
                        "Créé le : ${shortDate(report.createdAt)}",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    detailTarget = null
                    onReportHandled()
                }) {
                    Text("Fermer")
                }
            }
        )
    }

    // Dispute dialog
    disputeTarget?.let { report ->
        AlertDialog(
            onDismissRequest = { if (!state.disputing) disputeTarget = null },
            title = { Text("Contester la résolution") },
            text = {
                Column {
                    Text("#${report.id} · ${report.title}", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Expliquez pourquoi ce signalement n'est pas réellement résolu. " +
                                "Il sera rouvert et l'agent en sera informé.",
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { if (it.length <= MAX_REASON) reason = it },
                        label = { Text("Justification") },
                        minLines = 3,
                        enabled = !state.disputing,
                        supportingText = { Text("${reason.length}/$MAX_REASON") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = reason.isNotBlank() && !state.disputing,
                    onClick = {
                        pendingDisputeId = report.id
                        vm.dispute(report.id, reason)
                        disputeTarget = null
                    },
                ) { Text(if (state.disputing) "Envoi…" else "Envoyer") }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.disputing,
                    onClick = { disputeTarget = null },
                ) { Text("Annuler") }
            },
        )
    }
}

@Composable
private fun FeedbackBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    Surface(
        color = if (isError) MaterialTheme.colorScheme.errorContainer
        else MaterialTheme.colorScheme.primaryContainer,
        contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer
        else MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(message, modifier = Modifier.weight(1f), fontSize = 13.sp)
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(24.dp)
            ) { Text("✕", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** Facebook-style Post Card for Reports */
@Composable
private fun ReportCard(
    r: ReportResponse,
    categoryName: String,
    showDisputeButton: Boolean,
    onClick: () -> Unit,
    onOpenComments: () -> Unit,
    onDispute: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            // Header Row (Avatar, Citizen Name, Date, Status & Priority Badges)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_person),
                        contentDescription = "Avatar",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Citizen #${r.id}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "$categoryName • ${shortDate(r.createdAt)}",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Surface(
                        color = statusColor(r.status).copy(alpha = 0.15f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = r.status.replace('_', ' '),
                            color = statusColor(r.status),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        color = priorityColor(r.priority).copy(alpha = 0.15f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = r.priority,
                            color = priorityColor(r.priority),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (r.title.isNotEmpty()) {
                Text(
                    text = r.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
            }

            if (r.description.isNotEmpty()) {
                Text(
                    text = r.description,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 20.sp
                )
                Spacer(Modifier.height(12.dp))
            }

            // Media / Picture Section
            if (r.mediaUrls.isNotEmpty()) {
                if (r.mediaUrls.size == 1) {
                    AsyncImage(
                        model = r.mediaUrls.first(),
                        contentDescription = "Report picture",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(r.mediaUrls) { url ->
                            AsyncImage(
                                model = url,
                                contentDescription = "Report picture",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(260.dp)
                                    .height(200.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                thickness = 1.dp
            )
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { onOpenComments() }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = "Comments",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Comments",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_map),
                        contentDescription = "Report location",
                        tint = Color.Gray,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Report #${r.id}",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }
            }

            if (showDisputeButton && r.status == "RESOLVED") {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onDispute, modifier = Modifier.fillMaxWidth()) {
                    Text("Contester")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommentsBottomSheet(
    report: ReportResponse,
    currentUser: AuthUser?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var comments by remember { mutableStateOf<List<PublicCommentDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    var commentText by remember { mutableStateOf("") }
    var replyingTo by remember { mutableStateOf<PublicCommentDto?>(null) }
    var posting by remember { mutableStateOf(false) }

    val isCitizen = currentUser?.role == "citizen" || currentUser == null

    fun loadComments() {
        loading = true
        error = null
        scope.launch(Dispatchers.IO) {
            try {
                val list = ReportRepository.getComments(report.id)
                withContext(Dispatchers.Main) {
                    comments = list
                    loading = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    error = e.toUserMessage()
                    loading = false
                }
            }
        }
    }

    LaunchedEffect(report.id) {
        loadComments()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Comments", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Report #${report.id} · ${report.title.ifEmpty { "Details" }}",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Close", fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            if (!isCitizen) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Text(
                        "Note: Only Citizens can post comments and replies.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            error?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
            }

            // Comments List (Newest top-level comments first)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (loading && comments.isEmpty()) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                } else if (comments.isEmpty()) {
                    Text(
                        "No comments yet. Be the first to comment!",
                        color = Color.Gray,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    val topLevelComments = comments
                        .filter { it.parentCommentId == null }
                        .sortedByDescending { it.id }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(topLevelComments, key = { it.id }) { topComment ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                CommentItem(
                                    comment = topComment,
                                    isCitizen = isCitizen,
                                    onReplyClick = { replyingTo = topComment }
                                )

                                val replies = comments
                                    .filter { it.parentCommentId == topComment.id }
                                    .sortedBy { it.id }
                                if (replies.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier.padding(start = 28.dp, top = 2.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        replies.forEach { reply ->
                                            CommentItem(
                                                comment = reply,
                                                parentAuthorName = topComment.authorName ?: "Citizen",
                                                isCitizen = isCitizen,
                                                onReplyClick = { replyingTo = topComment },
                                                isReply = true
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Reply target indicator banner
            replyingTo?.let { parent ->
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Replying to ${parent.authorName ?: "Citizen"}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        TextButton(onClick = { replyingTo = null }) {
                            Text("Cancel", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Input Row (Citizen only)
            if (isCitizen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = commentText,
                        onValueChange = { commentText = it },
                        placeholder = { Text(if (replyingTo != null) "Write a reply…" else "Write a comment…") },
                        modifier = Modifier.weight(1f),
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = !posting && commentText.isNotBlank(),
                        onClick = {
                            if (commentText.isBlank()) return@Button
                            posting = true
                            val textToSend = commentText.trim()
                            val parentId = replyingTo?.id
                            scope.launch(Dispatchers.IO) {
                                try {
                                    ReportRepository.addComment(report.id, textToSend, parentId)
                                    val updated = ReportRepository.getComments(report.id)
                                    withContext(Dispatchers.Main) {
                                        comments = updated
                                        commentText = ""
                                        replyingTo = null
                                        posting = false
                                    }
                                } catch (e: Exception) {
                                    withContext(Dispatchers.Main) {
                                        error = e.toUserMessage()
                                        posting = false
                                    }
                                }
                            }
                        },
                        shape = CircleShape
                    ) {
                        Text(if (posting) "…" else "Send")
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentItem(
    comment: PublicCommentDto,
    parentAuthorName: String? = null,
    isCitizen: Boolean,
    onReplyClick: () -> Unit,
    isReply: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        if (isReply) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(44.dp)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                        RoundedCornerShape(1.dp)
                    )
            )
            Spacer(Modifier.width(8.dp))
        }

        Surface(
            color = if (isReply) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Column(Modifier.padding(if (isReply) 8.dp else 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = comment.authorName ?: "Citizen",
                            fontSize = if (isReply) 12.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isReply) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                            else MaterialTheme.colorScheme.onSurface
                        )
                        if (isReply && !parentAuthorName.isNullOrBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = "↳ $parentAuthorName",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = comment.createdAt?.take(16)?.replace('T', ' ') ?: "",
                        fontSize = if (isReply) 9.sp else 10.sp,
                        color = Color.Gray
                    )
                }

                Spacer(Modifier.height(if (isReply) 2.dp else 4.dp))

                Text(
                    text = comment.content,
                    fontSize = if (isReply) 12.sp else 13.sp,
                    color = if (isReply) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f)
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (isCitizen) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "↩ Reply",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onReplyClick() }
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                    )
                }
            }
        }
    }
}

private fun shortDate(iso: String?): String =
    iso?.take(10) ?: ""