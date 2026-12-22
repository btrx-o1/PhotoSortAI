package com.batyrhan.photosortai

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.abs

private val Bg = Color(0xFF0B0B12)
private val Panel = Color(0xFF171722)
private val Purple = Color(0xFF9B8CFF)
private val Muted = Color(0xFF9292A5)

data class Photo(val uri: Uri, val name: String, val date: Long, val labels: List<String> = emptyList(), val hash: Long? = null)

class MainActivity : ComponentActivity() {
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) refreshSignal.value = refreshSignal.value + 1
    }
    companion object { val refreshSignal = mutableIntStateOf(0) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PhotoSortApp() }
    }
    fun requestPhotoPermission() {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        permission.launch(p)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoSortApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf<List<Photo>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf("Все") }
    var selectedCategory by remember { mutableStateOf("Все") }
    var status by remember { mutableStateOf("Разрешите доступ к фотографиям") }
    var scanned by remember { mutableStateOf(false) }
    val categories = listOf("Все", "Люди", "Автомобили", "Животные", "Природа", "Еда", "Документы", "Скриншоты", "Другое")
    val hasPermission = remember {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    }
    fun loadPhotos() {
        scope.launch {
            busy = true; progress = 0; status = "Читаем галерею…"
            val loaded = withContext(Dispatchers.IO) {
                val list = mutableListOf<Photo>()
                val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED)
                context.contentResolver.query(collection, projection, null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    while (c.moveToNext()) {
                        val id = c.getLong(idCol)
                        list.add(Photo(ContentUris.withAppendedId(collection, id), c.getString(nameCol) ?: "Фото", c.getLong(dateCol)))
                    }
                }
                list
            }
            photos = loaded
            status = if (loaded.isEmpty()) "Фотографии не найдены" else "Найдено фотографий: ${loaded.size}"
            busy = false
        }
    }
    LaunchedEffect(MainActivity.refreshSignal.intValue) {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED) loadPhotos()
    }
    val visible = when (tab) {
        "Дубликаты" -> photos.filter { it.hash != null && photos.count { p -> p.hash == it.hash } > 1 }
        else -> if (selectedCategory == "Все") photos else photos.filter { p -> p.labels.any { label -> matchesCategory(label, selectedCategory) } }
    }
    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Purple, onBackground = Color.White, onSurface = Color.White)) {
        Scaffold(containerColor = Bg, topBar = {
            TopAppBar(title = { Column { Text("PhotoSort", fontWeight = FontWeight.Bold, fontSize = 23.sp); Text("AI • приватная галерея", color = Muted, fontSize = 12.sp) } }, actions = {
                IconButton(onClick = { if (!busy) loadPhotos() }) { Icon(Icons.Default.Refresh, "Обновить", tint = Purple) }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg))
        }, bottomBar = {
            NavigationBar(containerColor = Panel) {
                NavigationBarItem(selected = tab == "Все", onClick = { tab = "Все" }, icon = { Icon(Icons.Default.PhotoLibrary, null) }, label = { Text("Фото") })
                NavigationBarItem(selected = tab == "Категории", onClick = { tab = "Категории" }, icon = { Icon(Icons.Default.AutoAwesome, null) }, label = { Text("Категории") })
                NavigationBarItem(selected = tab == "Дубликаты", onClick = { tab = "Дубликаты" }, icon = { Icon(Icons.Default.ContentCopy, null) }, label = { Text("Дубликаты") })
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Фотографии", photos.size.toString(), Modifier.weight(1f), Icons.Default.Image)
                    StatCard("Распознано", photos.count { it.labels.isNotEmpty() }.toString(), Modifier.weight(1f), Icons.Default.AutoAwesome)
                    StatCard("Дубликаты", (photos.size - photos.distinctBy { it.hash }.size).coerceAtLeast(0).toString(), Modifier.weight(1f), Icons.Default.ContentCopy)
                }
                Spacer(Modifier.height(14.dp))
                if (busy) { LinearProgressIndicator(progress = { if (photos.isEmpty()) 0f else progress.toFloat() / photos.size }, modifier = Modifier.fillMaxWidth(), color = Purple) }
                Text(status, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
                if (tab == "Категории") {
                    Text("Умные альбомы", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    categories.forEach { cat ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Panel).clickable { selectedCategory = cat; tab = "Все" }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(categoryIcon(cat), null, tint = Purple)
                            Text(cat, Modifier.weight(1f).padding(start = 12.dp))
                            Text(if (cat == "Все") photos.size.toString() else photos.count { p -> p.labels.any { matchesCategory(it, cat) } }.toString(), color = Muted)
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (tab == "Дубликаты") "Похожие копии" else "Недавние фотографии", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (tab == "Дубликаты") Text("Сравнение по изображению", color = Muted, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    if (photos.isEmpty()) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Collections, null, tint = Purple, modifier = Modifier.size(48.dp))
                                Text("Ваша галерея ждёт анализа", fontWeight = FontWeight.SemiBold)
                                Text("Нажмите кнопку ниже, чтобы начать", color = Muted, fontSize = 12.sp)
                                Spacer(Modifier.height(12.dp))
                                Button(onClick = {
                                    (context as? MainActivity)?.requestPhotoPermission()
                                }) { Text("Открыть галерею") }
                            }
                        }
                    } else if (visible.isEmpty()) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { Text(if (tab == "Дубликаты") "Дубликаты не найдены" else "Для этой категории пока нет фото", color = Muted) }
                    } else {
                        LazyVerticalGrid(columns = GridCells.Fixed(3), contentPadding = PaddingValues(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            items(visible, key = { it.uri.toString() }) { photo ->
                                Column(Modifier.clip(RoundedCornerShape(12.dp)).background(Panel)) {
                                    AsyncImage(photo.uri, null, Modifier.fillMaxWidth().aspectRatio(1f), contentScale = ContentScale.Crop)
                                    Text(photo.labels.firstOrNull() ?: photo.name, Modifier.padding(6.dp), color = Muted, fontSize = 10.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                if (tab != "Категории" && photos.isNotEmpty()) {
                    Button(onClick = {
                        if (!busy) scope.launch {
                            busy = true; status = "ИИ анализирует фотографии…"
                            val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
                            val analyzed = photos.toMutableList()
                            withContext(Dispatchers.IO) {
                                analyzed.indices.forEach { i ->
                                    try {
                                        val bmp = context.contentResolver.openInputStream(analyzed[i].uri)?.use { BitmapFactory.decodeStream(it) }
                                        if (bmp != null) {
                                            val labels = labeler.process(InputImage.fromBitmap(bmp, 0)).await().filter { it.confidence >= 0.55f }.map { it.text }
                                            analyzed[i] = analyzed[i].copy(labels = labels, hash = perceptualHash(bmp))
                                            bmp.recycle()
                                        }
                                    } catch (_: Exception) { }
                                    progress = i + 1
                                    photos = analyzed.toList()
                                }
                            }
                            labeler.close(); photos = analyzed; busy = false; scanned = true
                            status = "Готово! Обработано ${analyzed.count { it.labels.isNotEmpty() }} из ${analyzed.size} фото"
                        }
                    }, modifier = Modifier.fillMaxWidth(), enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Purple, contentColor = Color(0xFF151322))) {
                        Icon(Icons.Default.AutoAwesome, null); Spacer(Modifier.width(8.dp)); Text(if (busy) "Анализ… $progress/${photos.size}" else if (scanned) "Повторить анализ" else "Запустить ИИ-сортировку", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable private fun StatCard(title: String, value: String, modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Panel).padding(10.dp)) {
        Icon(icon, null, tint = Purple, modifier = Modifier.size(18.dp)); Text(value, fontSize = 21.sp, fontWeight = FontWeight.Bold); Text(title, fontSize = 10.sp, color = Muted, maxLines = 1)
    }
}
private fun categoryIcon(cat: String) = when (cat) {
    "Люди" -> Icons.Default.Face
    "Автомобили" -> Icons.Default.DirectionsCar
    "Животные" -> Icons.Default.Pets
    "Природа" -> Icons.Default.LocalFlorist
    "Еда" -> Icons.Default.Restaurant
    "Документы" -> Icons.Default.Description
    "Скриншоты" -> Icons.Default.Image
    else -> Icons.Default.PhotoLibrary
}
private fun matchesCategory(label: String, category: String): Boolean {
    val s = label.lowercase()
    return when (category) {
        "Люди" -> listOf("person", "people", "face", "human", "man", "woman", "child").any { it in s }
        "Автомобили" -> listOf("car", "vehicle", "automobile", "truck", "motorcycle").any { it in s }
        "Животные" -> listOf("animal", "dog", "cat", "bird", "horse", "pet").any { it in s }
        "Природа" -> listOf("nature", "plant", "flower", "tree", "landscape", "sky", "mountain", "sea").any { it in s }
        "Еда" -> listOf("food", "dish", "fruit", "vegetable", "meal").any { it in s }
        "Документы" -> listOf("document", "text", "paper", "receipt", "book").any { it in s }
        "Скриншоты" -> false
        else -> false
    }
}
private fun perceptualHash(bitmap: Bitmap): Long {
    val small = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
    val pixels = IntArray(64); small.getPixels(pixels, 0, 8, 0, 0, 8, 8)
    val gray = pixels.map { p -> (((p shr 16) and 255) * 299 + ((p shr 8) and 255) * 587 + (p and 255) * 114) / 1000 }
    val avg = gray.average(); var hash = 0L
    gray.forEachIndexed { i, v -> if (v >= avg) hash = hash or (1L shl i) }
    small.recycle(); return hash
}
