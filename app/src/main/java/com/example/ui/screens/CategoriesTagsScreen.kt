package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.CategoryEntity
import com.example.data.db.TagEntity
import com.example.data.db.TxType
import com.example.data.repo.CategoryDeleteResult
import com.example.ui.components.CategoryIconMapper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CategoriesTagsScreen(
    categories: List<CategoryEntity>,
    tags: List<TagEntity>,
    onSaveCategory: (CategoryEntity?, String, String?, String, String, String) -> Unit,
    onDeleteCategory: suspend (String) -> CategoryDeleteResult,
    onMigrateAndDeleteCategory: (String, String) -> Unit,
    onSaveTag: (TagEntity?, String, String) -> Unit,
    onDeleteTag: (TagEntity) -> Unit,
    onExpandDefaultCategories: suspend () -> Int = { 0 },
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tabIndex by remember { mutableIntStateOf(0) } // 0: 支出分类, 1: 收入分类, 2: 标签
    var showCatEditor by remember { mutableStateOf(false) }
    var editingCat by remember { mutableStateOf<CategoryEntity?>(null) }
    var defaultParentIdForNew by remember { mutableStateOf<String?>(null) }

    var showTagEditor by remember { mutableStateOf(false) }
    var editingTag by remember { mutableStateOf<TagEntity?>(null) }

    var migrationTargetDialog by remember { mutableStateOf<Triple<CategoryEntity, Int, Int>?>(null) }
    var selectedMigrationTargetId by remember { mutableStateOf<String?>(null) }

    val activeType = if (tabIndex == 1) TxType.INCOME else TxType.EXPENSE
    val typeCategories = remember(categories, activeType) { categories.filter { it.type == activeType } }
    val parents = remember(typeCategories) { typeCategories.filter { it.parentId == null } }
    val childrenMap = remember(typeCategories) { typeCategories.filter { it.parentId != null }.groupBy { it.parentId!! } }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("分类与标签管理") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (tabIndex != 2) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    val added = onExpandDefaultCategories()
                                    val msg = if (added > 0) "已补充 $added 个常用细分分类" else "常用细分分类已齐全"
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("expand_categories_btn"),
                        ) {
                            Text("补充细分")
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (tabIndex == 2) {
                        editingTag = null
                        showTagEditor = true
                    } else {
                        editingCat = null
                        defaultParentIdForNew = null
                        showCatEditor = true
                    }
                },
                modifier = Modifier.testTag("add_category_or_tag_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "新增")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PrimaryTabRow(selectedTabIndex = tabIndex) {
                Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("支出分类") })
                Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("收入分类") })
                Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("账单标签") })
            }

            if (tabIndex == 2) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(tags, key = { it.id }) { tag ->
                        val color = CategoryIconMapper.parseColor(tag.color, MaterialTheme.colorScheme.primary)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(color),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text("#${tag.name}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    editingTag = tag
                                    showTagEditor = true
                                }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "编辑标签")
                                }
                                IconButton(onClick = { onDeleteTag(tag) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除标签", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(parents, key = { it.id }) { parent ->
                        val catColor = CategoryIconMapper.parseColor(parent.color, MaterialTheme.colorScheme.primary)
                        val children = childrenMap[parent.id].orEmpty()
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(catColor.copy(alpha = 0.15f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = CategoryIconMapper.iconForKey(parent.icon),
                                            contentDescription = parent.name,
                                            tint = catColor,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        parent.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = {
                                            editingCat = null
                                            defaultParentIdForNew = parent.id
                                            showCatEditor = true
                                        },
                                    ) {
                                        Text("+子分类")
                                    }
                                    IconButton(onClick = {
                                        editingCat = parent
                                        defaultParentIdForNew = null
                                        showCatEditor = true
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "编辑分类", modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                val res = onDeleteCategory(parent.id)
                                                if (res is CategoryDeleteResult.RequiresMigration) {
                                                    selectedMigrationTargetId = parents.firstOrNull { it.id != parent.id }?.id
                                                    migrationTargetDialog = Triple(parent, res.txCount, res.subCount)
                                                }
                                            }
                                        },
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "删除分类",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                if (children.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        children.forEach { child ->
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    editingCat = child
                                                    defaultParentIdForNew = parent.id
                                                    showCatEditor = true
                                                },
                                                label = { Text(child.name) },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = CategoryIconMapper.iconForKey(child.icon),
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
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

    if (showCatEditor) {
        CategoryEditorDialog(
            existing = editingCat,
            type = activeType,
            parentId = editingCat?.parentId ?: defaultParentIdForNew,
            parents = parents,
            onDismiss = { showCatEditor = false },
            onConfirm = { name, parentId, icon, color ->
                onSaveCategory(editingCat, name, parentId, activeType, icon, color)
                showCatEditor = false
            },
        )
    }

    if (showTagEditor) {
        var tagName by remember { mutableStateOf(editingTag?.name ?: "") }
        var tagColor by remember { mutableStateOf(editingTag?.color ?: CategoryIconMapper.presetPaletteHexes.first()) }
        AlertDialog(
            onDismissRequest = { showTagEditor = false },
            title = { Text(if (editingTag == null) "新增标签" else "编辑标签") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = tagName,
                        onValueChange = { tagName = it },
                        label = { Text("标签名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CategoryIconMapper.presetPaletteHexes.forEach { hex ->
                            val c = CategoryIconMapper.parseColor(hex, Color.Gray)
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(
                                        width = if (tagColor == hex) 3.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        shape = CircleShape,
                                    )
                                    .clickable { tagColor = hex },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (tagName.isNotBlank()) {
                            onSaveTag(editingTag, tagName, tagColor)
                            showTagEditor = false
                        }
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showTagEditor = false }) { Text("取消") }
            },
        )
    }

    migrationTargetDialog?.let { (cat, txCount, subCount) ->
        val candidates = parents.filter { it.id != cat.id }
        AlertDialog(
            onDismissRequest = { migrationTargetDialog = null },
            title = { Text("迁移并删除「${cat.name}」") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "该分类下有 $txCount 笔交易、$subCount 个子分类。请选择将交易迁移到哪个目标分类后再删除：",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (candidates.isEmpty()) {
                        Text("没有其他同类型分类可迁移，请先新增一个分类。", color = MaterialTheme.colorScheme.error)
                    } else {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            candidates.forEach { target ->
                                FilterChip(
                                    selected = selectedMigrationTargetId == target.id,
                                    onClick = { selectedMigrationTargetId = target.id },
                                    label = { Text(target.name) },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val targetId = selectedMigrationTargetId
                TextButton(
                    enabled = targetId != null,
                    onClick = {
                        if (targetId != null) {
                            onMigrateAndDeleteCategory(cat.id, targetId)
                            migrationTargetDialog = null
                        }
                    },
                ) { Text("迁移并删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { migrationTargetDialog = null }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryEditorDialog(
    existing: CategoryEntity?,
    type: String,
    parentId: String?,
    parents: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onConfirm: (String, String?, String, String) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var chosenParentId by remember { mutableStateOf(parentId) }
    var chosenIcon by remember { mutableStateOf(existing?.icon ?: "category") }
    var chosenColor by remember { mutableStateOf(existing?.color ?: CategoryIconMapper.presetPaletteHexes.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    existing != null -> "编辑分类"
                    chosenParentId != null -> "新增二级子分类"
                    else -> "新增一级分类 (${if (type == TxType.INCOME) "收入" else "支出"})"
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("分类名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (existing == null && parents.isNotEmpty()) {
                    Text("所属一级分类（可选，不选则为一级分类）", style = MaterialTheme.typography.labelSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = chosenParentId == null,
                            onClick = { chosenParentId = null },
                            label = { Text("作为一级分类") },
                        )
                        parents.forEach { p ->
                            FilterChip(
                                selected = chosenParentId == p.id,
                                onClick = {
                                    chosenParentId = p.id
                                    chosenColor = p.color
                                },
                                label = { Text(p.name) },
                            )
                        }
                    }
                }
                Text("选择颜色", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CategoryIconMapper.presetPaletteHexes.forEach { hex ->
                        val c = CategoryIconMapper.parseColor(hex, Color.Gray)
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(
                                    width = if (chosenColor == hex) 3.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape,
                                )
                                .clickable { chosenColor = hex },
                        )
                    }
                }
                Text("选择图标", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CategoryIconMapper.availableIcons.take(20).forEach { (key, vec) ->
                        val selected = chosenIcon == key
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                )
                                .clickable { chosenIcon = key },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(vec, contentDescription = key, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name.trim(), chosenParentId, chosenIcon, chosenColor)
                    }
                },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
