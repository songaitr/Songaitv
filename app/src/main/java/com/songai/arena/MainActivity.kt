
package com.songai.arena

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.media.AudioManager
import android.media.ToneGenerator
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import java.io.BufferedReader
import java.io.InputStreamReader

private val Navy = Color(0xFF071329)
private val Panel = Color(0xFF0D1D3B)
private val Gold = Color(0xFFE7B957)
private val Cyan = Color(0xFF38C7F4)
private val Purple = Color(0xFF9C62FF)
private val Green = Color(0xFF39D98A)
private val Red = Color(0xFFFF5364)

data class QuizQuestion(
    val id: Long,
    val category: String,
    val difficulty: String,
    val question: String,
    val answer: String
)

class QuestionStore(context: android.content.Context) :
    SQLiteOpenHelper(context, "songai_arena.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE questions(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "category TEXT NOT NULL," +
                "difficulty TEXT NOT NULL," +
                "question TEXT NOT NULL," +
                "answer TEXT NOT NULL," +
                "used INTEGER NOT NULL DEFAULT 0)"
        )

        val samples = listOf(
            arrayOf("Coğrafya", "Kolay", "Türkiye'nin en uzun nehri hangisidir?", "Kızılırmak"),
            arrayOf("Bilim", "Kolay", "Suyun kimyasal formülü nedir?", "H₂O"),
            arrayOf("Tarih", "Orta", "İstanbul hangi yıl fethedilmiştir?", "1453"),
            arrayOf("Genel Kültür", "Orta", "Dünyanın en büyük okyanusu hangisidir?", "Pasifik Okyanusu"),
            arrayOf("Müzik", "Kolay", "Bağlamada en kalın tel grubuna ne ad verilir?", "Bam telleri")
        )

        samples.forEach { row ->
            val values = ContentValues().apply {
                put("category", row[0])
                put("difficulty", row[1])
                put("question", row[2])
                put("answer", row[3])
            }
            db.insert("questions", null, values)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun all(): List<QuizQuestion> {
        val result = mutableListOf<QuizQuestion>()
        readableDatabase.rawQuery(
            "SELECT id,category,difficulty,question,answer FROM questions ORDER BY id DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += QuizQuestion(
                    cursor.getLong(0),
                    cursor.getString(1),
                    cursor.getString(2),
                    cursor.getString(3),
                    cursor.getString(4)
                )
            }
        }
        return result
    }

    fun add(category: String, difficulty: String, question: String, answer: String) {
        val values = ContentValues().apply {
            put("category", category)
            put("difficulty", difficulty)
            put("question", question)
            put("answer", answer)
        }
        writableDatabase.insert("questions", null, values)
    }

    fun update(item: QuizQuestion) {
        val values = ContentValues().apply {
            put("category", item.category)
            put("difficulty", item.difficulty)
            put("question", item.question)
            put("answer", item.answer)
        }
        writableDatabase.update(
            "questions",
            values,
            "id=?",
            arrayOf(item.id.toString())
        )
    }

    fun delete(id: Long) {
        writableDatabase.delete("questions", "id=?", arrayOf(id.toString()))
    }

    fun deleteMany(ids: Set<Long>) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(",") { "?" }
        writableDatabase.delete(
            "questions",
            "id IN ($placeholders)",
            ids.map { it.toString() }.toTypedArray()
        )
    }

    fun random(): QuizQuestion? =
        all().filter { it.question.isNotBlank() }.shuffled().firstOrNull()

    fun importCsv(uri: Uri, resolver: android.content.ContentResolver): Int {
        var count = 0
        resolver.openInputStream(uri)?.use { stream ->
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                lines.drop(1).forEach { line ->
                    val parts = line.split(';', ',', '\t')
                    if (parts.size >= 3 &&
                        parts[1].isNotBlank() &&
                        parts[2].isNotBlank()
                    ) {
                        add(
                            parts[0].trim().trim('"').ifBlank { "Genel Kültür" },
                            "Orta",
                            parts[1].trim().trim('"'),
                            parts[2].trim().trim('"')
                        )
                        count++
                    }
                }
            }
        }
        return count
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var store: QuestionStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = QuestionStore(this)
        setContent { ArenaApp(store) }
    }
}

@Composable
private fun ArenaApp(store: QuestionStore) {
    var page by remember { mutableStateOf("home") }
    var questions by remember { mutableStateOf(store.all()) }
    var current by remember { mutableStateOf<QuizQuestion?>(null) }
    var seconds by remember { mutableIntStateOf(30) }
    var duration by remember { mutableIntStateOf(30) }
    var announcement by remember { mutableStateOf("CEVABINIZI YORUMLARA YAZIN!") }
    var running by remember { mutableStateOf(false) }
    var reveal by remember { mutableStateOf(false) }
    var aiInfo by remember {
        mutableStateOf("Yapay zekâ soru üretimi için güvenli sunucu adresi henüz tanımlanmadı.")
    }

    val tone = remember { ToneGenerator(AudioManager.STREAM_MUSIC, 55) }
    val context = LocalContext.current

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val count = store.importCsv(uri, context.contentResolver)
            questions = store.all()
            aiInfo = "$count soru içe aktarıldı."
        }
    }

    BackHandler(enabled = page != "home") {
        running = false
        page = "home"
    }

    LaunchedEffect(page, running, seconds) {
        if (page == "stage" && running && seconds > 0) {
            delay(1000)
            seconds--
            if (seconds in 1..10) {
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 100)
            }
            if (seconds == 0) {
                reveal = true
                running = false
                tone.startTone(ToneGenerator.TONE_PROP_NACK, 700)
            }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Gold,
            background = Navy,
            surface = Panel
        )
    ) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF101F40),
                        Color(0xFF030814),
                        Color(0xFF080D1B)
                    )
                )
            )
        ) {
            when (page) {
                "home" -> HomeScreen(
                    questions.size,
                    onStart = {
                        current = store.random()
                        seconds = duration
                        reveal = false
                        running = true
                        page = "stage"
                    },
                    onAdmin = { page = "admin" },
                    onBank = { page = "bank" },
                    onAi = { page = "ai" },
                    onSettings = { page = "settings" }
                )

                "stage" -> StageScreen(
                    current,
                    seconds,
                    announcement,
                    reveal,
                    onPause = { running = !running },
                    onExit = {
                        running = false
                        page = "home"
                    },
                    onNext = {
                        current = store.random()
                        seconds = duration
                        reveal = false
                        running = true
                        tone.startTone(ToneGenerator.TONE_PROP_ACK, 250)
                    },
                    onReveal = {
                        reveal = true
                        running = false
                    }
                )

                "admin" -> AdminScreen(
                    onBack = { page = "home" },
                    onBank = { page = "bank" },
                    onAi = { page = "ai" },
                    onSettings = { page = "settings" },
                    onStage = {
                        current = store.random()
                        seconds = duration
                        reveal = false
                        running = true
                        page = "stage"
                    }
                )

@Composable
private fun BankScreen(
    items: List<QuizQuestion>,
    onBack: () -> Unit,
    onAdd: (String, String, String, String) -> Unit,
    onUpdate: (QuizQuestion) -> Unit,
    onDeleteMany: (Set<Long>) -> Unit,
    onImport: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var editing by remember { mutableStateOf<QuizQuestion?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    val filtered = items.filter {
        search.isBlank() ||
            it.question.contains(search, true) ||
            it.answer.contains(search, true) ||
            it.category.contains(search, true)
    }

    Column(
        Modifier.fillMaxSize().padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, null, tint = Gold)
            }
            Column(Modifier.weight(1f)) {
                Text("SORU BANKASI", color = Color.White,
                    fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Text("${items.size} kayıt • ${selected.size} seçili",
                    color = Gold, fontSize = 12.sp)
            }
            IconButton(onClick = onImport) {
                Icon(Icons.Default.UploadFile, null, tint = Cyan)
            }
        }

        // Tek satırlık yeni soru alanı
        OutlinedButton(
            onClick = { showAdd = true },
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text("YENİ SORU EKLE")
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.ExpandMore, null)
        }

        Spacer(Modifier.height(10.dp))

        Text("SORU LİSTESİ", color = Gold,
            fontWeight = FontWeight.Bold, fontSize = 17.sp)

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Soru, cevap veya kategori ara...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    selected = if (
                        filtered.isNotEmpty() &&
                        filtered.all { it.id in selected }
                    ) emptySet()
                    else selected + filtered.map { it.id }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Tümünü seç")
            }

            Button(
                onClick = { showDelete = true },
                enabled = selected.isNotEmpty(),
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Red
                )
            ) {
                Icon(Icons.Default.Delete, null)
                Text("Sil (${selected.size})")
            }
        }

        // Soru tablosu
        Row(
            Modifier.fillMaxWidth()
                .background(Color(0xFF16294A), RoundedCornerShape(6.dp))
                .padding(8.dp)
        ) {
            Text("Seç", color = Gold, modifier = Modifier.width(42.dp))
            Text("Kategori / Soru / Cevap",
                color = Gold, modifier = Modifier.weight(1f))
            Text("Düzenle", color = Gold)
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(filtered, key = { it.id }) { item ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(Panel, RoundedCornerShape(8.dp))
                        .border(
                            1.dp,
                            if (item.id in selected) Cyan
                            else Color(0xFF263957),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = item.id in selected,
                        onCheckedChange = {
                            selected = if (it) selected + item.id
                            else selected - item.id
                        }
                    )

                    Column(Modifier.weight(1f).padding(5.dp)) {
                        Text(
                            "${item.category} • ${item.difficulty}",
                            color = Cyan, fontSize = 11.sp
                        )
                        Text(item.question, color = Color.White,
                            fontWeight = FontWeight.SemiBold)
                        Text("Cevap: ${item.answer}",
                            color = Gold, fontSize = 12.sp)
                    }

                    IconButton(onClick = { editing = item }) {
                        Icon(Icons.Default.Edit, null, tint = Cyan)
                    }
                }
            }
        }
    }

    // Yeni soru penceresi
    if (showAdd) {
        var category by remember { mutableStateOf("Genel Kültür") }
        var difficulty by remember { mutableStateOf("Orta") }
        var question by remember { mutableStateOf("") }
        var answer by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Yeni soru ekle") },
            text = {
                Column {
                    Field("Kategori", category) { category = it }
                    Field("Zorluk", difficulty) { difficulty = it }
                    Field("Soru", question) { question = it }
                    Field("Doğru cevap", answer) { answer = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (question.isNotBlank() && answer.isNotBlank()) {
                        onAdd(category, difficulty, question, answer)
                        showAdd = false
                    }
                }) { Text("Kaydet", color = Green) }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) {
                    Text("İptal")
                }
            }
        )
    }

    // Düzenleme penceresi
    editing?.let { item ->
        var category by remember(item.id) { mutableStateOf(item.category) }
        var difficulty by remember(item.id) { mutableStateOf(item.difficulty) }
        var question by remember(item.id) { mutableStateOf(item.question) }
        var answer by remember(item.id) { mutableStateOf(item.answer) }

        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Soruyu düzenle") },
            text = {
                Column {
                    Field("Kategori", category) { category = it }
                    Field("Zorluk", difficulty) { difficulty = it }
                    Field("Soru", question) { question = it }
                    Field("Doğru cevap", answer) { answer = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (question.isNotBlank() && answer.isNotBlank()) {
                        onUpdate(item.copy(
                            category = category,
                            difficulty = difficulty,
                            question = question,
                            answer = answer
                        ))
                        editing = null
                    }
                }) { Text("Kaydet", color = Green) }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) {
                    Text("İptal")
                }
            }
        )
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Soruları sil?") },
            text = { Text("${selected.size} soru kalıcı olarak silinecek.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteMany(selected)
                    selected = emptySet()
                    showDelete = false
                }) { Text("Sil", color = Red) }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) {
                    Text("Vazgeç")
                }
            }
        )
    }
}


                "ai" -> AiScreen(
                    info = aiInfo,
                    onBack = { page = "admin" },
                    onInfo = { aiInfo = it }
                )

                "settings" -> SettingsScreen(
                    duration,
                    announcement,
                    onBack = { page = "admin" },
                    onDuration = { duration = it },
                    onAnnouncement = { announcement = it }
                )
            }
        }
    }
}

@Composable
private fun Brand() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "♫  SongAI",
            color = Color.White,
            fontSize = 27.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            "ARENA",
            color = Gold,
            fontSize = 29.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 4.sp
        )
    }
}

@Composable
private fun PanelCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier.fillMaxWidth()
            .background(Panel, RoundedCornerShape(20.dp))
            .border(1.dp, Gold.copy(alpha = .65f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        content = content
    )
}

@Composable
private fun ArenaButton(
    text: String,
    color: Color = Gold,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = Color(0xFF071329)
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        if (icon != null) {
            Icon(icon, null)
            Spacer(Modifier.width(9.dp))
        }
        Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
private fun HomeScreen(
    count: Int,
    onStart: () -> Unit,
    onAdmin: () -> Unit,
    onBank: () -> Unit,
    onAi: () -> Unit,
    onSettings: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Spacer(Modifier.height(24.dp))
        Brand()
        Spacer(Modifier.height(14.dp))
        PanelCard {
            Text("CANLI YARIŞMA PLATFORMU", color = Cyan, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Sahne hazır. Yarışmayı başlat!", color = Color.White, fontSize = 19.sp)
            Text("Soru bankası: $count soru", color = Gold)
        }
        Spacer(Modifier.height(8.dp))
        ArenaButton("YARIŞMAYI BAŞLAT", Red, onStart, Icons.Default.PlayArrow)
        ArenaButton("YÖNETİM PANELİ", Gold, onAdmin, Icons.Default.Dashboard)
        ArenaButton("SORU BANKASI", Cyan, onBank, Icons.Default.Storage)
        ArenaButton("YAPAY ZEKÂ SORU MERKEZİ", Purple, onAi, Icons.Default.AutoAwesome)
        ArenaButton("AYARLAR", Color(0xFFB8C5D9), onSettings, Icons.Default.Settings)
        Spacer(Modifier.weight(1f))
        Text("SONGAI ARENA  •  CANLI YARIŞMA", color = Color.Gray, fontSize = 11.sp)
    }
}

@Composable
private fun AdminScreen(
    onBack: () -> Unit,
    onBank: () -> Unit,
    onAi: () -> Unit,
    onSettings: () -> Unit,
    onStage: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, null, tint = Gold)
            }
            Text("YÖNETİM PANELİ", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        }
        Brand()
        PanelCard {
            Text("Yarışma kontrol merkezi", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Yarışma ekranına geçtiğinde bu panel tamamen gizlenir.", color = Color.LightGray)
        }
        ArenaButton("YARIŞMA EKRANINI AÇ", Red, onStage, Icons.Default.LiveTv)
        ArenaButton("SORU BANKASINI YÖNET", Cyan, onBank, Icons.Default.Storage)
        ArenaButton("YAPAY ZEKÂ SORU MERKEZİ", Purple, onAi, Icons.Default.AutoAwesome)
        ArenaButton("YARIŞMA VE SES AYARLARI", Gold, onSettings, Icons.Default.Tune)
    }
}

@Composable
private fun StageScreen(
    question: QuizQuestion?,
    seconds: Int,
    announcement: String,
    reveal: Boolean,
    onPause: () -> Unit,
    onExit: () -> Unit,
    onNext: () -> Unit,
    onReveal: () -> Unit
) {
    val context = LocalContext.current

    DisposableEffect(Unit) {
        val player = MediaPlayer.create(context, R.raw.arena_theme)
        player?.isLooping = true
        player?.setVolume(0.28f, 0.28f)
        player?.start()
        onDispose {
            player?.stop()
            player?.release()
        }
    }

    LaunchedEffect(question?.id) {
        if (question != null) {
            val cue = MediaPlayer.create(context, R.raw.arena_start)
            cue?.setOnCompletionListener { it.release() }
            cue?.start()
        }
    }

    LaunchedEffect(reveal) {
        if (reveal) {
            val cue = MediaPlayer.create(context, R.raw.arena_correct)
            cue?.setOnCompletionListener { it.release() }
            cue?.start()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.arena_stage),
            contentDescription = "SongAI Arena yarışma sahnesi",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(Modifier.fillMaxSize().background(Color(0x66030A18)))

        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("● CANLI YARIŞMA", color = Red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("SongAI ARENA", color = Gold, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                IconButton(onClick = onExit) {
                    Icon(Icons.Default.Close, null, tint = Color.White)
                }
            }

            Text("GÜNÜN SORUSU", color = Gold, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)

            Box(
                Modifier.fillMaxWidth().weight(1f).padding(vertical = 14.dp)
                    .background(Color(0xFF081735), RoundedCornerShape(22.dp))
                    .border(2.dp, Gold, RoundedCornerShape(22.dp))
                    .padding(22.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    question?.question ?: "Yönetim panelinden yarışmayı başlatın",
                    color = Color.White,
                    fontSize = 29.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    lineHeight = 37.sp
                )
            }

            Box(
                Modifier.size(154.dp)
                    .background(Color(0xFF030A18), RoundedCornerShape(100.dp))
                    .border(5.dp, if (seconds <= 10) Red else Cyan, RoundedCornerShape(100.dp)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(seconds.toString(), color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Black)
                    Text("SANİYE", color = Gold, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                announcement,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
                    .background(Color(0xFF651629), RoundedCornerShape(16.dp))
                    .padding(16.dp)
            )

            if (reveal) {
                Text(
                    "DOĞRU CEVAP: ${question?.answer ?: "—"}",
                    color = Green,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Pause, null)
                    Text("Duraklat")
                }
                Button(
                    onClick = onReveal,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Green)
                ) {
                    Text("Cevabı göster")
                }
                Button(
                    onClick = onNext,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Gold)
                ) {
                    Text("Sonraki")
                }
            }
        }
    }
}

@Composable
private fun BankScreen(
    items: List<QuizQuestion>,
    onBack: () -> Unit,
    onAdd: (String, String, String, String) -> Unit,
    onUpdate: (QuizQuestion) -> Unit,
    onDeleteMany: (Set<Long>) -> Unit,
    onImport: () -> Unit
) {
    var category by remember { mutableStateOf("Genel Kültür") }
    var difficulty by remember { mutableStateOf("Orta") }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var editing by remember { mutableStateOf<QuizQuestion?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val filtered = items.filter {
        val term = search.trim()
        term.isBlank() ||
            it.question.contains(term, true) ||
            it.answer.contains(term, true) ||
            it.category.contains(term, true)
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, null, tint = Gold)
            }
            Column(Modifier.weight(1f)) {
                Text("SORU BANKASI", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Text("${items.size} kayıt • ${selected.size} seçili", color = Gold, fontSize = 12.sp)
            }
            IconButton(onClick = onImport) {
                Icon(Icons.Default.UploadFile, null, tint = Cyan)
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Soru, cevap veya kategori ara...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true
        )

        Spacer(Modifier.height(8.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    selected = if (selected.size == filtered.size) {
                        emptySet()
                    } else {
                        filtered.map { it.id }.toSet()
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (filtered.isNotEmpty() && selected.size == filtered.size) "Seçimi kaldır" else "Tümünü seç")
            }

            Button(
                onClick = { showDeleteDialog = true },
                enabled = selected.isNotEmpty(),
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Red)
            ) {
                Icon(Icons.Default.Delete, null)
                Text("Sil (${selected.size})")
            }
        }

        Spacer(Modifier.height(8.dp))

        PanelCard {
            Text("YENİ SORU EKLE", color = Gold, fontWeight = FontWeight.Bold)
            Field("Kategori", category) { category = it }
            Field("Zorluk", difficulty) { difficulty = it }
            Field("Soru", question) { question = it }
            Field("Doğru cevap", answer) { answer = it }

            ArenaButton(
                "SORUYU KAYDET",
                Green,
                {
                    if (question.isNotBlank() && answer.isNotBlank()) {
                        onAdd(category, difficulty, question, answer)
                        question = ""
                        answer = ""
                    }
                },
                Icons.Default.Add
            )
        }

        Spacer(Modifier.height(10.dp))

        Text("SORU LİSTESİ", color = Gold, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(5.dp))

        Row(
            Modifier.fillMaxWidth().background(Color(0xFF16294A), RoundedCornerShape(6.dp)).padding(7.dp)
        ) {
            Text("Seç", color = Gold, modifier = Modifier.width(38.dp), fontSize = 11.sp)
            Text("Kategori / Soru / Cevap", color = Gold, modifier = Modifier.weight(1f), fontSize = 11.sp)
            Text("İşlem", color = Gold, fontSize = 11.sp)
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(filtered, key = { it.id }) { item ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(Panel, RoundedCornerShape(8.dp))
                        .border(
                            1.dp,
                            if (item.id in selected) Cyan else Color(0xFF263957),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 4.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = item.id in selected,
                        onCheckedChange = { checked ->
                            selected = if (checked) selected + item.id else selected - item.id
                        },
                        modifier = Modifier.width(38.dp)
                    )

                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            item.category + " • " + item.difficulty,
                            color = Cyan,
                            fontSize = 10.sp
                        )
                        Text(
                            item.question,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Cevap: ${item.answer}",
                            color = Gold,
                            fontSize = 11.sp
                        )
                    }

                    IconButton(
                        onClick = { editing = item }
                    ) {
                        Icon(Icons.Default.Edit, null, tint = Cyan)
                    }
                }
            }
        }

        Text(
            "İpucu: Birden fazla soruyu işaretleyerek topluca silebilirsin.",
            color = Color.Gray,
            fontSize = 10.sp
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Soruları sil?") },
            text = {
                Text("${selected.size} soru kalıcı olarak silinecek. Bu işlem geri alınamaz.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteMany(selected)
                        selected = emptySet()
                        showDeleteDialog = false
                    }
                ) {
                    Text("Evet, sil", color = Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Vazgeç")
                }
            }
        )
    }

    editing?.let { item ->
        var editCategory by remember(item.id) { mutableStateOf(item.category) }
        var editDifficulty by remember(item.id) { mutableStateOf(item.difficulty) }
        var editQuestion by remember(item.id) { mutableStateOf(item.question) }
        var editAnswer by remember(item.id) { mutableStateOf(item.answer) }

        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Soruyu düzenle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Field("Kategori", editCategory) { editCategory = it }
                    Field("Zorluk", editDifficulty) { editDifficulty = it }
                    Field("Soru", editQuestion) { editQuestion = it }
                    Field("Doğru cevap", editAnswer) { editAnswer = it }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (editQuestion.isNotBlank() && editAnswer.isNotBlank()) {
                            onUpdate(
                                item.copy(
                                    category = editCategory,
                                    difficulty = editDifficulty,
                                    question = editQuestion,
                                    answer = editAnswer
                                )
                            )
                            editing = null
                        }
                    }
                ) {
                    Text("Kaydet", color = Green)
                }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) {
                    Text("İptal")
                }
            }
        )
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onValue: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = Color.LightGray, fontSize = 12.sp)
        BasicTextField(
            value,
            onValue,
            Modifier.fillMaxWidth()
                .background(Color(0xFF061024), RoundedCornerShape(9.dp))
                .padding(12.dp),
            textStyle = androidx.compose.ui.text.TextStyle(
                color = Color.White,
                fontSize = 15.sp
            ),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(label, color = Color.Gray)
                inner()
            }
        )
    }
}

@Composable
private fun AiScreen(
    info: String,
    onBack: () -> Unit,
    onInfo: (String) -> Unit
) {
    var category by remember { mutableStateOf("Genel Kültür") }
    var difficulty by remember { mutableStateOf("Orta") }
    var amount by remember { mutableStateOf("20") }

    Column(
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, null, tint = Gold)
            }
            Text("YAPAY ZEKÂ SORU MERKEZİ", color = Color.White, fontWeight = FontWeight.Bold)
        }

        PanelCard {
            Text("AI ile soru üretimi", color = Purple, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                "Kategori, zorluk ve soru sayısını seç. Üretilen sorular onayından sonra bankaya kaydedilecek.",
                color = Color.LightGray
            )
            Field("Kategori", category) { category = it }
            Field("Zorluk (Kolay / Orta / Zor)", difficulty) { difficulty = it }
            Field("Soru adedi", amount) { amount = it }

            ArenaButton(
                "SORU ÜRETİMİ İÇİN SUNUCUYU HAZIRLA",
                Purple,
                {
                    onInfo(
                        "AI arayüzü hazır. Gerçek üretim için güvenli bir backend ve sunucu adresi/API yapılandırması gerekiyor. API anahtarı APK içine konulmayacak. Henüz dış API çağrısı yapılmıyor."
                    )
                },
                Icons.Default.AutoAwesome
            )
        }

        Text(info, color = Gold, fontSize = 13.sp)
        Text(
            "Güvenlik: OpenAI API anahtarı uygulamaya gömülmez. Sunucu tarafında saklanır. API kullanımı ayrıca ücretlendirilebilir.",
            color = Color.Gray,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun SettingsScreen(
    duration: Int,
    announcement: String,
    onBack: () -> Unit,
    onDuration: (Int) -> Unit,
    onAnnouncement: (String) -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, null, tint = Gold)
            }
            Text("YARIŞMA AYARLARI", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp)
        }

        PanelCard {
            Text("Soru süresi", color = Gold, fontWeight = FontWeight.Bold)
            Text("$duration saniye", color = Color.White, fontSize = 23.sp)
            Slider(
                value = duration.toFloat(),
                onValueChange = { onDuration(it.toInt()) },
                valueRange = 10f..90f,
                steps = 15
            )
            Text("Yorum duyurusu", color = Gold, fontWeight = FontWeight.Bold)
            Field("Ekranda gösterilecek metin", announcement, onAnnouncement)
        }

        PanelCard {
            Text("Ses sistemi", color = Gold, fontWeight = FontWeight.Bold)
            Text(
                "Yarışma sahnesinde özgün, uygulama içinde üretilmiş atmosfer müziği döngüde çalar. Geri sayım uyarıları ayrıca verilir. Doğru cevapta kısa kutlama tonu çalar. Ses seviyesi ve sahne müziği ayarları sonraki sürümde genişletilebilir.",
                color = Color.LightGray
            )
        }
    }
}
