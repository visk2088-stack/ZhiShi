package com.tomatofocus.hyper.feature.whitelist

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tomatofocus.hyper.core.data.db.WhitelistAppEntity
import com.tomatofocus.hyper.core.data.db.WhitelistDao
import com.tomatofocus.hyper.core.data.db.WhitelistProfileEntity
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTheme
import com.tomatofocus.hyper.core.util.AppCatalogRepository
import com.tomatofocus.hyper.core.util.InstalledAppInfo
import com.tomatofocus.hyper.guard.WhitelistResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixCapsuleShape
import top.yukonga.miuix.kmp.theme.miuixShape
import top.yukonga.miuix.kmp.utils.overScrollVertical
import javax.inject.Inject

@HiltViewModel
class WhitelistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val whitelistDao: WhitelistDao,
    private val prefs: UserPreferencesRepository,
    val appCatalog: AppCatalogRepository,
    private val whitelistResolver: WhitelistResolver,
) : ViewModel() {

    val profiles: StateFlow<List<WhitelistProfileEntity>> = whitelistDao.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _allApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val allApps: StateFlow<List<InstalledAppInfo>> = _allApps

    private val _selectedPackages = MutableStateFlow<List<String>>(emptyList())
    val selectedPackages: StateFlow<List<String>> = _selectedPackages

    private val _currentProfile = MutableStateFlow<WhitelistProfileEntity?>(null)
    val currentProfile: StateFlow<WhitelistProfileEntity?> = _currentProfile

    init {
        viewModelScope.launch {
            _allApps.value = appCatalog.loadLaunchableApps(context.packageName)
        }
    }

    fun loadProfile(profileId: Long) {
        viewModelScope.launch {
            val profile = whitelistDao.getProfileById(profileId) ?: whitelistDao.getDefaultProfile() ?: return@launch
            _currentProfile.value = profile
            // Clean out uninstalled apps automatically
            val rawApps = whitelistDao.getApps(profile.id).sortedBy { it.sortOrder }.map { it.packageName }
            val installed = rawApps.filter { appCatalog.isPackageInstalled(it) }
            if (installed.size != rawApps.size) {
                savePackages(profile.id, installed)
            } else {
                _selectedPackages.value = installed
            }
        }
    }

    fun toggleApp(pkg: String) {
        val profileId = _currentProfile.value?.id ?: return
        val current = _selectedPackages.value.toMutableList()
        if (pkg in current) current.remove(pkg) else current.add(pkg)
        _selectedPackages.value = current
        viewModelScope.launch { savePackages(profileId, current) }
    }

    fun moveSelected(pkg: String, delta: Int) {
        val profileId = _currentProfile.value?.id ?: return
        val list = _selectedPackages.value.toMutableList()
        val idx = list.indexOf(pkg)
        if (idx < 0) return
        val newIdx = (idx + delta).coerceIn(0, list.lastIndex)
        if (newIdx == idx) return
        list.removeAt(idx)
        list.add(newIdx, pkg)
        _selectedPackages.value = list
        viewModelScope.launch { savePackages(profileId, list) }
    }

    fun renameProfile(newName: String) {
        val profile = _currentProfile.value ?: return
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val updated = profile.copy(name = trimmed)
            whitelistDao.updateProfile(updated)
            _currentProfile.value = updated
        }
    }

    fun createProfile(name: String) {
        val trimmed = name.trim().ifEmpty { "新方案" }
        viewModelScope.launch {
            val id = whitelistDao.insertProfile(WhitelistProfileEntity(name = trimmed, isDefault = false))
            prefs.updateActiveProfileId(id)
            loadProfile(id)
        }
    }

    fun deleteCurrentProfile(onDeleted: () -> Unit) {
        val profile = _currentProfile.value ?: return
        if (profile.isDefault || profiles.value.size <= 1) return
        viewModelScope.launch {
            whitelistDao.clearApps(profile.id)
            whitelistDao.deleteProfile(profile.id)
            val fallback = whitelistDao.getDefaultProfile() ?: whitelistDao.getAllProfiles().firstOrNull()
            if (fallback != null) {
                prefs.updateActiveProfileId(fallback.id)
            }
            onDeleted()
        }
    }

    private suspend fun savePackages(profileId: Long, packages: List<String>) {
        whitelistDao.clearApps(profileId)
        whitelistDao.insertApps(packages.mapIndexed { idx, pkg -> WhitelistAppEntity(profileId, pkg, idx) })
        whitelistResolver.updateCachedProfileApps(profileId, packages.toSet())
    }
}

@Composable
fun WhitelistEditorScreen(
    profileId: Long,
    viewModel: WhitelistViewModel,
    onBack: () -> Unit,
) {
    LaunchedEffect(profileId) {
        viewModel.loadProfile(profileId)
    }

    val profile by viewModel.currentProfile.collectAsState()
    val allApps by viewModel.allApps.collectAsState()
    val selectedPkgs by viewModel.selectedPackages.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var query by remember { mutableStateOf("") }
    var searchExpanded by remember { mutableStateOf(false) }
    var onlyRecommended by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showNewDialog by remember { mutableStateOf(false) }
    var dialogText by remember { mutableStateOf("") }

    val filtered = remember(allApps, query, onlyRecommended) {
        allApps.filter { app ->
            val matchQuery = query.isBlank() ||
                app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            val matchRec = !onlyRecommended || app.isRecommendedStudy
            matchQuery && matchRec
        }
    }
    val grouped = remember(filtered) { filtered.groupBy { it.sectionLetter } }
    val letters = remember(grouped) { grouped.keys.toList() }

    Scaffold(
        containerColor = TomatoTheme.colors.pageBackground,
        topBar = {
            SmallTopAppBar(
                title = profile?.name ?: "允许的应用",
                color = TomatoTheme.colors.pageBackground,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        dialogText = profile?.name.orEmpty()
                        showRenameDialog = true
                    }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "重命名")
                    }
                    IconButton(onClick = {
                        dialogText = ""
                        showNewDialog = true
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = "新建方案")
                    }
                    if (profile?.isDefault == false) {
                        IconButton(onClick = { viewModel.deleteCurrentProfile(onBack) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除方案", tint = TomatoTheme.colors.danger)
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollVertical(),
                contentPadding = PaddingValues(start = 12.dp, end = 24.dp, bottom = 36.dp, top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Search Bar + Recommended Filter Chip
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        InputField(
                            query = query,
                            onQueryChange = { query = it },
                            onSearch = { searchExpanded = false },
                            expanded = searchExpanded,
                            onExpandedChange = { searchExpanded = it },
                            label = "搜索应用名称或包名",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(miuixCapsuleShape())
                                    .background(if (!onlyRecommended) MiuixTheme.colorScheme.primary else TomatoTheme.colors.cardSurface)
                                    .clickable { onlyRecommended = false }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    "全部 (${allApps.size})",
                                    fontSize = 13.sp,
                                    color = if (!onlyRecommended) Color.White else TomatoTheme.colors.textPrimary,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(miuixCapsuleShape())
                                    .background(if (onlyRecommended) MiuixTheme.colorScheme.primary else TomatoTheme.colors.cardSurface)
                                    .clickable { onlyRecommended = true }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    "推荐学习类",
                                    fontSize = 13.sp,
                                    color = if (onlyRecommended) Color.White else TomatoTheme.colors.textPrimary,
                                )
                            }
                        }
                    }
                }

                // Selected Apps (reorderable for quick dock order)
                if (selectedPkgs.isNotEmpty() && query.isBlank()) {
                    item { SmallTitle("已允许（${selectedPkgs.size}）· 可调整快捷坞顺序") }
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column {
                                selectedPkgs.forEachIndexed { idx, pkg ->
                                    val label = remember(pkg) { viewModel.appCatalog.getAppLabel(pkg) }
                                    val icon = remember(pkg) { viewModel.appCatalog.getAppIcon(pkg, 96) }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (icon != null) {
                                            Image(icon, null, modifier = Modifier.size(36.dp).clip(miuixShape(9.dp)))
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            label,
                                            fontSize = 15.sp,
                                            color = TomatoTheme.colors.textPrimary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { viewModel.moveSelected(pkg, -1) },
                                            enabled = idx > 0,
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(Icons.Rounded.ArrowUpward, null, modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(
                                            onClick = { viewModel.moveSelected(pkg, 1) },
                                            enabled = idx < selectedPkgs.lastIndex,
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(Icons.Rounded.ArrowDownward, null, modifier = Modifier.size(16.dp))
                                        }
                                        Checkbox(
                                            checked = true,
                                            onCheckedChange = { viewModel.toggleApp(pkg) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // System always-allowed section (locked)
                if (query.isBlank() && !onlyRecommended) {
                    item { SmallTitle("系统必放行（不可移除）") }
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Lock, null, tint = TomatoTheme.colors.textSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "知时、桌面、系统界面、输入法、电话/通话、闹钟响铃、权限弹窗",
                                        fontSize = 13.sp,
                                        color = TomatoTheme.colors.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                }

                // All apps grouped A-Z
                letters.forEach { letter ->
                    item(key = "hdr_$letter") { SmallTitle(letter) }
                    item(key = "grp_$letter") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column {
                                grouped[letter].orEmpty().forEach { app ->
                                    val checked = app.packageName in selectedPkgs
                                    val icon = remember(app.packageName) { viewModel.appCatalog.getAppIcon(app.packageName, 96) }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { viewModel.toggleApp(app.packageName) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (icon != null) {
                                            Image(icon, null, modifier = Modifier.size(36.dp).clip(miuixShape(9.dp)))
                                        } else {
                                            Box(modifier = Modifier.size(36.dp).clip(miuixShape(9.dp)).background(TomatoTheme.colors.subtleSurface))
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(app.label, fontSize = 15.sp, color = TomatoTheme.colors.textPrimary, maxLines = 1)
                                            if (app.isRecommendedStudy) {
                                                Text("推荐学习", fontSize = 11.sp, color = TomatoTheme.colors.success)
                                            }
                                        }
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { viewModel.toggleApp(app.packageName) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Right-edge A-Z quick index bar
            if (letters.size > 3) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(top = 48.dp, bottom = 48.dp, end = 3.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    letters.forEach { letter ->
                        Text(
                            text = letter,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable {
                                    val baseOffset = 1 + (if (selectedPkgs.isNotEmpty() && query.isBlank()) 2 else 0) +
                                        (if (query.isBlank() && !onlyRecommended) 2 else 0)
                                    val targetIdx = baseOffset + letters.indexOf(letter) * 2
                                    scope.launch { listState.animateScrollToItem(targetIdx) }
                                }
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
        }
    }

    SuperDialog(
        show = showRenameDialog,
        title = "重命名方案",
        onDismissRequest = { showRenameDialog = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(value = dialogText, onValueChange = { dialogText = it }, label = "方案名称", modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton("取消", { showRenameDialog = false }, modifier = Modifier.weight(1f))
                Button(
                    onClick = {
                        viewModel.renameProfile(dialogText)
                        showRenameDialog = false
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) { Text("保存", color = Color.White) }
            }
        }
    }

    SuperDialog(
        show = showNewDialog,
        title = "新建白名单方案",
        onDismissRequest = { showNewDialog = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(value = dialogText, onValueChange = { dialogText = it }, label = "例如：背单词 / 刷题", modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton("取消", { showNewDialog = false }, modifier = Modifier.weight(1f))
                Button(
                    onClick = {
                        viewModel.createProfile(dialogText)
                        showNewDialog = false
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) { Text("创建", color = Color.White) }
            }
        }
    }
}
