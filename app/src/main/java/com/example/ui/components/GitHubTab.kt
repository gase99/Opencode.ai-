package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.agent.GitHubRepo
import com.example.ui.PersianText
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.viewmodel.AgentUiState

@Composable
fun GitHubTab(
    uiState: AgentUiState,
    onRefreshRepos: () -> Unit,
    onConnectRepo: (GitHubRepo) -> Unit,
    onDisconnectRepo: () -> Unit,
    onOpenDir: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onCloseFile: () -> Unit,
    onQueueFileAndPr: (filePath: String, newBranch: String, content: String, commitMsg: String, openPr: Boolean, prTitle: String) -> Unit,
    onQueueCreateIssue: (title: String, body: String) -> Unit,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var repoSubTab by rememberSaveable { mutableIntStateOf(0) }
    var showCreateFileDialog by remember { mutableStateOf(false) }
    var showCreateIssueDialog by remember { mutableStateOf(false) }

    if (uiState.openedRepoFile != null) {
        BackHandler { onCloseFile() }
    } else if (uiState.connectedRepo != null && uiState.currentRepoPath.isNotBlank()) {
        BackHandler {
            val parent = uiState.currentRepoPath.substringBeforeLast('/', "")
            onOpenDir(parent)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.gitHubTokenInput.isBlank()) {
                EmptyGitHubTokenState(onOpenSetup = onOpenSetup)
                return@Column
            }

            if (!uiState.gitHubError.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            text = uiState.gitHubError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            val connected = uiState.connectedRepo
            if (connected == null) {
                // لیست مخازن کاربر
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("جستجو در مخازن GitHub...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onRefreshRepos,
                        enabled = !uiState.isLoadingGitHub,
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("github_refresh_button"),
                    ) {
                        if (uiState.isLoadingGitHub) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = PersianText.GITHUB_REFRESH_REPOS)
                        }
                    }
                }

                val filtered = remember(uiState.repos, searchQuery) {
                    if (searchQuery.isBlank()) uiState.repos
                    else uiState.repos.filter {
                        it.fullName.contains(searchQuery, ignoreCase = true) ||
                            it.description.contains(searchQuery, ignoreCase = true)
                    }
                }

                if (filtered.isEmpty() && !uiState.isLoadingGitHub) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("مخزنی یافت نشد", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "دکمه به‌روزرسانی را بزنید یا دسترسی‌های توکن GitHub خود را بررسی کنید.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filtered, key = { it.id }) { repo ->
                            RepoCard(repo = repo, onConnect = { onConnectRepo(repo) })
                        }
                    }
                }
            } else {
                // نمای مخزن متصل
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = connected.fullName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "شاخه پیش‌فرض: ${connected.defaultBranch} • ${if (connected.isPrivate) "خصوصی" else "عمومی"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        OutlinedButton(
                            onClick = onDisconnectRepo,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تغییر مخزن")
                        }
                    }
                }

                TabRow(selectedTabIndex = repoSubTab) {
                    Tab(
                        selected = repoSubTab == 0,
                        onClick = { repoSubTab = 0 },
                        text = { Text(PersianText.GITHUB_FILES_TAB) },
                    )
                    Tab(
                        selected = repoSubTab == 1,
                        onClick = { repoSubTab = 1 },
                        text = { Text("${PersianText.GITHUB_ISSUES_TAB} (${uiState.repoIssues.size})") },
                    )
                    Tab(
                        selected = repoSubTab == 2,
                        onClick = { repoSubTab = 2 },
                        text = { Text("${PersianText.GITHUB_PRS_TAB} (${uiState.repoPullRequests.size})") },
                    )
                }

                when (repoSubTab) {
                    0 -> {
                        val opened = uiState.openedRepoFile
                        if (opened != null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    IconButton(
                                        onClick = onCloseFile,
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                                    }
                                    Text(
                                        text = opened.path,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontFamily = JetBrainsMonoFamily,
                                    )
                                }
                                LtrCodeBlock(code = opened.decodedContent, title = opened.name)
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (uiState.currentRepoPath.isNotBlank()) {
                                        IconButton(
                                            onClick = {
                                                val parent = uiState.currentRepoPath.substringBeforeLast('/', "")
                                                onOpenDir(parent)
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize(),
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "پوشه قبل")
                                        }
                                    }
                                    Text(
                                        text = "/${uiState.currentRepoPath}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontFamily = JetBrainsMonoFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Button(
                                    onClick = { showCreateFileDialog = true },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("github_create_file_pr_button"),
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(PersianText.GITHUB_NEW_FILE_PR)
                                }
                            }

                            if (uiState.isLoadingGitHub) {
                                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    items(uiState.repoContents, key = { it.path }) { item ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (item.type == "dir") onOpenDir(item.path)
                                                    else onOpenFile(item.path)
                                                },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Icon(
                                                    imageVector = if (item.type == "dir") Icons.Filled.Folder else Icons.Filled.Description,
                                                    contentDescription = item.type,
                                                    tint = if (item.type == "dir") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                                                )
                                                Text(
                                                    text = item.name,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontFamily = JetBrainsMonoFamily,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                if (item.type != "dir") {
                                                    Text(
                                                        text = "${item.size} B",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Button(
                                onClick = { showCreateIssueDialog = true },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("github_new_issue_button"),
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(PersianText.GITHUB_NEW_ISSUE)
                            }
                        }
                        if (uiState.repoIssues.isEmpty()) {
                            Text(
                                text = "هیچ Issue بازی در این مخزن وجود ندارد.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(uiState.repoIssues, key = { it.number }) { issue ->
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Icon(
                                                    Icons.Filled.BugReport,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Text(
                                                    text = "#${issue.number} ${issue.title}",
                                                    style = MaterialTheme.typography.titleMedium,
                                                )
                                            }
                                            if (issue.body.isNotBlank()) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = issue.body,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 3,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        if (uiState.repoPullRequests.isEmpty()) {
                            Text(
                                text = "هیچ Pull Request بازی در این مخزن وجود ندارد.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(uiState.repoPullRequests, key = { it.number }) { pr ->
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Icon(
                                                    Icons.Filled.CallSplit,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Text(
                                                    text = "#${pr.number} ${pr.title}",
                                                    style = MaterialTheme.typography.titleMedium,
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "${pr.headRef} -> ${pr.baseRef} • ${pr.author}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary,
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

    if (showCreateFileDialog && uiState.connectedRepo != null) {
        CreateGitHubFilePrDialog(
            defaultBase = uiState.connectedRepo.defaultBranch,
            onDismiss = { showCreateFileDialog = false },
            onSubmit = { path, branch, content, msg, openPr, prTitle ->
                showCreateFileDialog = false
                onQueueFileAndPr(path, branch, content, msg, openPr, prTitle)
            },
        )
    }

    if (showCreateIssueDialog) {
        CreateIssueDialog(
            onDismiss = { showCreateIssueDialog = false },
            onSubmit = { title, body ->
                showCreateIssueDialog = false
                onQueueCreateIssue(title, body)
            },
        )
    }
}

@Composable
private fun RepoCard(
    repo: GitHubRepo,
    onConnect: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = repo.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = buildString {
                            if (repo.language.isNotBlank()) append("${repo.language} • ")
                            append("شاخه: ${repo.defaultBranch}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onConnect,
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(PersianText.GITHUB_CONNECT_REPO)
                }
            }
            if (repo.description.isNotBlank()) {
                Text(
                    text = repo.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(15.dp))
                    Text("${repo.stars}", style = MaterialTheme.typography.labelSmall)
                }
                Text(
                    text = if (repo.isPrivate) "مخزن خصوصی" else "مخزن عمومی",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
private fun EmptyGitHubTokenState(onOpenSetup: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = PersianText.GITHUB_EMPTY_TOKEN,
                style = MaterialTheme.typography.bodyLarge,
            )
            Button(
                onClick = onOpenSetup,
                modifier = Modifier.height(48.dp),
            ) {
                Text("ورود به تنظیمات کلیدها")
            }
        }
    }
}

@Composable
private fun CreateGitHubFilePrDialog(
    defaultBase: String,
    onDismiss: () -> Unit,
    onSubmit: (path: String, branch: String, content: String, commitMsg: String, openPr: Boolean, prTitle: String) -> Unit,
) {
    var filePath by rememberSaveable { mutableStateOf("agent_notes/hello.md") }
    var branch by rememberSaveable { mutableStateOf("agent/feature-update") }
    var content by rememberSaveable { mutableStateOf("# فایل ایجادشده توسط ایجنت کد\n\nاین فایل از طریق حالت Build ایجاد شد.\n") }
    var commitMsg by rememberSaveable { mutableStateOf("Add agent_notes/hello.md") }
    var openPr by rememberSaveable { mutableStateOf(true) }
    var prTitle by rememberSaveable { mutableStateOf("ایجاد فایل جدید توسط ایجنت کد") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ایجاد فایل در شاخه جدید و PR") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = filePath,
                        onValueChange = { filePath = it },
                        label = { Text("مسیر فایل (Path)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = branch,
                        onValueChange = { branch = it },
                        label = { Text("نام شاخه جدید (از روی $defaultBase)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("محتوای فایل") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = commitMsg,
                    onValueChange = { commitMsg = it },
                    label = { Text("پیام Commit") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = openPr, onCheckedChange = { openPr = it })
                    Text("ارسال Pull Request به شاخه $defaultBase")
                }
                if (openPr) {
                    OutlinedTextField(
                        value = prTitle,
                        onValueChange = { prTitle = it },
                        label = { Text("عنوان Pull Request") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(filePath, branch, content, commitMsg, openPr, prTitle) },
                enabled = filePath.isNotBlank() && branch.isNotBlank(),
            ) {
                Text("ارسال به صف تأیید")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف")
            }
        },
    )
}

@Composable
private fun CreateIssueDialog(
    onDismiss: () -> Unit,
    onSubmit: (title: String, body: String) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(PersianText.GITHUB_NEW_ISSUE) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("عنوان Issue") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("توضیحات") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(title, body) },
                enabled = title.isNotBlank(),
            ) {
                Text("ارسال به صف تأیید")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف")
            }
        },
    )
}
