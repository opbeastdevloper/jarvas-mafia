package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.DocumentType
import com.example.core.JarvisEngine
import com.example.core.TaskExecution
import com.example.core.TaskStatus
import com.example.core.UiState
import com.example.core.WorkspaceDocument
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun HistoryTasksScreen(
    tasksState: UiState<List<TaskExecution>>,
    documentsState: UiState<List<WorkspaceDocument>>,
    onSaveDocument: (title: String, folder: String, content: String, docType: DocumentType, existingId: String?) -> Unit,
    onDeleteDocument: (WorkspaceDocument) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var editingDoc by remember { mutableStateOf<WorkspaceDocument?>(null) }
    var showDocEditor by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                ) {
                    SegmentedButton(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        modifier = Modifier.testTag("tab_task_history")
                    ) { Text("Task History") }
                    SegmentedButton(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        modifier = Modifier.testTag("tab_documents")
                    ) { Text("Documents") }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(if (selectedTab == 0) "Search tasks or engines..." else "Search documents or folders...")
                    },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .testTag("history_search_input")
                )

                if (selectedTab == 0) {
                    TasksList(tasksState, searchQuery)
                } else {
                    DocumentsList(
                        documentsState = documentsState,
                        query = searchQuery,
                        onEdit = {
                            editingDoc = it
                            showDocEditor = true
                        },
                        onDelete = onDeleteDocument
                    )
                }
            }
        }

        if (selectedTab == 1) {
            FloatingActionButton(
                onClick = {
                    editingDoc = null
                    showDocEditor = true
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("new_document_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Create new document")
            }
        }
    }

    if (showDocEditor) {
        DocumentEditorDialog(
            existing = editingDoc,
            onDismiss = { showDocEditor = false },
            onSave = { title, folder, content, type ->
                onSaveDocument(title, folder, content, type, editingDoc?.id)
                showDocEditor = false
            }
        )
    }
}

@Composable
private fun TasksList(state: UiState<List<TaskExecution>>, query: String) {
    when (state) {
        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is UiState.Error -> Text(state.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        is UiState.Success -> {
            val q = query.trim().lowercase()
            val filtered = state.data.filter {
                q.isEmpty() || it.title.lowercase().contains(q) || it.engine.lowercase().contains(q) || it.status.lowercase().contains(q)
            }
            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Rounded.History, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                    Spacer(Modifier.height(10.dp))
                    Text("No executed tasks yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Voice commands, AI calls, volume actions, and security decisions are audited here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id.ifBlank { "${it.title}_${it.actionType}" } }) { task ->
                        TaskItemCard(task)
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskItemCard(task: TaskExecution) {
    val status = TaskStatus.fromRaw(task.status)
    val engine = JarvisEngine.fromRaw(task.engine)
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val timeText = task.createdAt?.toDate()?.let { formatter.format(it) } ?: "Just now"

    val statusColor = when (status) {
        TaskStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary
        TaskStatus.FAILED, TaskStatus.DENIED, TaskStatus.CANCELLED -> MaterialTheme.colorScheme.error
        TaskStatus.PENDING, TaskStatus.RUNNING -> MaterialTheme.colorScheme.primary
        TaskStatus.APPROVED -> MaterialTheme.colorScheme.secondary
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = engine.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = status.label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor
                )
            }
            Text(
                text = task.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (task.details.isNotBlank()) {
                Text(
                    text = task.details,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "$timeText • ${task.actionType}" + if (task.permissionRequired) " • Approval Logged" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
            )
        }
    }
}

@Composable
private fun DocumentsList(
    documentsState: UiState<List<WorkspaceDocument>>,
    query: String,
    onEdit: (WorkspaceDocument) -> Unit,
    onDelete: (WorkspaceDocument) -> Unit
) {
    when (documentsState) {
        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is UiState.Error -> Text(documentsState.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        is UiState.Success -> {
            val q = query.trim().lowercase()
            val filtered = documentsState.data.filter {
                q.isEmpty() || it.title.lowercase().contains(q) || it.folder.lowercase().contains(q) || it.content.lowercase().contains(q)
            }
            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Rounded.Description, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                    Spacer(Modifier.height(10.dp))
                    Text("No saved documents", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Create notes, code snippets, summaries, or save AI multi-step plans.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id.ifBlank { it.title } }) { doc ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${doc.folder.uppercase()} • ${DocumentType.fromRaw(doc.docType).label.uppercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Row {
                                        IconButton(onClick = { onEdit(doc) }) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit document")
                                        }
                                        IconButton(onClick = { onDelete(doc) }) {
                                            Icon(
                                                Icons.Rounded.Delete,
                                                contentDescription = "Delete document",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                                Text(doc.title, style = MaterialTheme.typography.titleMedium)
                                if (doc.content.isNotBlank()) {
                                    Text(
                                        text = doc.content,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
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

@Composable
private fun DocumentEditorDialog(
    existing: WorkspaceDocument?,
    onDismiss: () -> Unit,
    onSave: (title: String, folder: String, content: String, docType: DocumentType) -> Unit
) {
    var title by remember(existing) { mutableStateOf(existing?.title.orEmpty()) }
    var folder by remember(existing) { mutableStateOf(existing?.folder ?: "General") }
    var content by remember(existing) { mutableStateOf(existing?.content.orEmpty()) }
    var docType by remember(existing) { mutableStateOf(DocumentType.fromRaw(existing?.docType)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New Document" else "Edit Document") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    label = { Text("Folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DocumentType.entries.forEach { t ->
                        FilterChip(
                            selected = docType == t,
                            onClick = { docType = t },
                            label = { Text(t.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Content") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) onSave(title.trim(), folder.trim().ifBlank { "General" }, content, docType)
                },
                enabled = title.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
