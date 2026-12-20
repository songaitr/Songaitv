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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

data class QuizQuestion(val id: Long, val category: String, val difficulty: String, val question: String, val answer: String)

class QuestionStore(context: android.content.Context) : SQLiteOpenHelper(context, "songai_arena.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE questions(id INTEGER PRIMARY KEY AUTOINCREMENT, category TEXT NOT NULL, difficulty TEXT NOT NULL, question TEXT NOT NULL, answer TEXT NOT NULL, used INTEGER NOT NULL DEFAULT 0)")
        val samples = listOf(
            arrayOf("Coğrafya", "Kolay", "Türkiye'nin en uzun nehri hangisidir?", "Kızılırmak"),
            arrayOf("Bilim", "Kolay", "Suyun kimyasal formülü nedir?", "H₂O"),
            arrayOf("Tarih", "Orta", "İstanbul hangi yıl fethedilmiştir?", "1453"),
            arrayOf("Genel Kültür", "Orta", "Dünyanın en büyük okyanusu hangisidir?", "Pasifik Okyanusu"),
            arrayOf("Müzik", "Kolay", "Bağlamada en kalın tel grubuna ne ad verilir?", "Bam telleri")
        )
        samples.forEach { row ->
            val v = ContentValues().apply { put("category", row[0]); put("difficulty", row[1]); put("question", row[2]); put("answer", row[3]) }
            db.insert("questions", null, v)
        }
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    fun all(): List<QuizQuestion> {
        val out = mutableListOf<QuizQuestion>()
        readableDatabase.rawQuery("SELECT id,category,difficulty,question,answer FROM questions ORDER BY id DESC", null).use { c ->
            while (c.moveToNext()) out += QuizQuestion(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4))
        }
        return out
    }
    fun add(category: String, difficulty: String, question: String, answer: String) {
        val v = ContentValues().apply { put("category", category); put("difficulty", difficulty); put("question", question); put("answer", answer) }
        writableDatabase.insert("questions", null, v)
    }
    fun delete(id: Long) { writableDatabase.delete("questions", "id=?", arrayOf(id.toString())) }
    fun random(): QuizQuestion? = all().filter { it.question.isNotBlank() }.shuffled().firstOrNull()
    fun importCsv(uri: Uri, resolver: android.content.ContentResolver): Int {
        var count = 0
        resolver.openInputStream(uri)?.use { stream ->
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                lines.drop(1).forEach { line ->
                    val p = line.split(';', ',', '\t')
                    if (p.size >= 3 && p[1].isNotBlank() && p[2].isNotBlank()) {
                        add(p[0].ifBlank { "Genel Kültür" }, "Orta", p[1].trim().trim('"'), p[2].trim().trim('"')); count++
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
    var aiInfo by remember { mutableStateOf("Yapay zekâ soru üretimi için güvenli sunucu adresi henüz tanımlanmadı.") }
    val tone = remember { ToneGenerator(AudioManager.STREAM_MUSIC, 55) }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { val n = store.importCsv(uri, context.contentResolver); questions = store.all(); aiInfo = "$n soru içe aktarıldı." }
    }
    BackHandler(enabled = page != "home") { running = false; page = "home" }
    LaunchedEffect(page, running, seconds) {
        if (page == "stage" && running && seconds > 0) {
            delay(1000); seconds--
            if (seconds in 1..10) tone.startTone(ToneGenerator.TONE_PROP_BEEP, 100)
            if (seconds == 0) { reveal = true; running = false; tone.startTone(ToneGenerator.TONE_PROP_NACK, 700) }
        }
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Gold, background = Navy, surface = Panel)) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF101F40), Color(0xFF030814), Color(0xFF080D1B))))) {
            when (page) {
                "home" -> HomeScreen(questions.size, onStart = { current = store.random(); seconds = duration; reveal = false; running = true; page = "stage" }, onAdmin = { page = "admin" }, onBank = { page = "bank" }, onAi = { page = "ai" }, onSettings = { page = "settings" })
                "stage" -> StageScreen(current, seconds, announcement, reveal, onPause = { running = !running }, onExit = { running = false; page = "home" }, onNext = { current = store.random(); seconds = duration; reveal = false; running = true; tone.startTone(ToneGenerator.TONE_PROP_ACK, 250) }, onReveal = { reveal = true; running = false })
                "admin" -> AdminScreen(onBack = { page = "home" }, onBank = { page = "bank" }, onAi = { page = "ai" }, onSettings = { page = "settings" }, onStage = { current = store.random(); seconds = duration; reveal = false; running = true; page = "stage" })
                "bank" -> BankScreen(questions, onBack = { page = "admin" }, onAdd = { c,d,q,a -> store.add(c,d,q,a); questions = store.all() }, onDelete = { store.delete(it); questions = store.all() }, onImport = { picker.launch(arrayOf("text/*", "text/csv", "application/vnd.ms-excel")) })
                "ai" -> AiScreen(info = aiInfo, onBack = { page = "admin" }, onInfo = { aiInfo = it })
                "settings" -> SettingsScreen(duration, announcement, onBack = { page = "admin" }, onDuration = { duration = it }, onAnnouncement = { announcement = it })
            }
        }
    }
}

@Composable private fun Brand() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("♫  SongAI", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        Text("ARENA", color = Gold, fontSize = 29.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
    }
}

@Composable private fun PanelCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(Panel, RoundedCornerShape(20.dp)).border(1.dp, Gold.copy(alpha = .65f), RoundedCornerShape(20.dp)).padding(16.dp), content = content)
}

@Composable private fun ArenaButton(text: String, color: Color = Gold, onClick: () -> Unit, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color(0xFF071329)), shape = RoundedCornerShape(14.dp)) {
        if (icon != null) { Icon(icon, null); Spacer(Modifier.width(9.dp)) }; Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable private fun HomeScreen(count: Int, onStart: () -> Unit, onAdmin: () -> Unit, onBank: () -> Unit, onAi: () -> Unit, onSettings: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Spacer(Modifier.height(24.dp)); Brand(); Spacer(Modifier.height(14.dp))
        PanelCard { Text("CANLI YARIŞMA PLATFORMU", color = Cyan, fontWeight = FontWeight.Bold); Spacer(Modifier.height(8.dp)); Text("Sahne hazır. Yarışmayı başlat!", color = Color.White, fontSize = 19.sp); Text("Soru bankası: $count soru", color = Gold) }
        Spacer(Modifier.height(8.dp)); ArenaButton("YARIŞMAYI BAŞLAT", Red, onStart, Icons.Default.PlayArrow)
        ArenaButton("YÖNETİM PANELİ", Gold, onAdmin, Icons.Default.Dashboard)
        ArenaButton("SORU BANKASI", Cyan, onBank, Icons.Default.Storage)
        ArenaButton("YAPAY ZEKÂ SORU MERKEZİ", Purple, onAi, Icons.Default.AutoAwesome)
        ArenaButton("AYARLAR", Color(0xFFB8C5D9), onSettings, Icons.Default.Settings)
        Spacer(Modifier.weight(1f)); Text("SONGAI ARENA  •  CANLI YARIŞMA", color = Color.Gray, fontSize = 11.sp)
    }
}

@Composable private fun AdminScreen(onBack: () -> Unit, onBank: () -> Unit, onAi: () -> Unit, onSettings: () -> Unit, onStage: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Gold) }; Text("YÖNETİM PANELİ", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold) }
        Brand()
        PanelCard { Text("Yarışma kontrol merkezi", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold); Text("Yarışma ekranına geçtiğinde bu panel tamamen gizlenir.", color = Color.LightGray) }
        ArenaButton("YARIŞMA EKRANINI AÇ", Red, onStage, Icons.Default.LiveTv)
        ArenaButton("SORU BANKASINI YÖNET", Cyan, onBank, Icons.Default.Storage)
        ArenaButton("YAPAY ZEKÂ SORU MERKEZİ", Purple, onAi, Icons.Default.AutoAwesome)
        ArenaButton("YARIŞMA VE SES AYARLARI", Gold, onSettings, Icons.Default.Tune)
    }
}

@Composable private fun StageScreen(question: QuizQuestion?, seconds: Int, announcement: String, reveal: Boolean, onPause: () -> Unit, onExit: () -> Unit, onNext: () -> Unit, onReveal: () -> Unit) {
    var paused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val player = MediaPlayer.create(context, R.raw.arena_theme)
        player?.isLooping = true
        player?.setVolume(0.28f, 0.28f)
        player?.start()
        onDispose { player?.stop(); player?.release() }
    }
    LaunchedEffect(question?.id) {
        if (question != null) { val cue = MediaPlayer.create(context, R.raw.arena_start); cue?.setOnCompletionListener { it.release() }; cue?.start() }
    }
    LaunchedEffect(reveal) {
        if (reveal) { val cue = MediaPlayer.create(context, R.raw.arena_correct); cue?.setOnCompletionListener { it.release() }; cue?.start() }
    }
    Box(Modifier.fillMaxSize()) {
        Image(painter = painterResource(R.drawable.arena_stage), contentDescription = "SongAI Arena yarışma sahnesi", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color(0x66030A18)))
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("● CANLI YARIŞMA", color = Red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("SongAI ARENA", color = Gold, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            IconButton(onClick = onExit) { Icon(Icons.Default.Close, null, tint = Color.White) }
        }
        Text("GÜNÜN SORUSU", color = Gold, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = 14.dp).background(Color(0xFF081735), RoundedCornerShape(22.dp)).border(2.dp, Gold, RoundedCornerShape(22.dp)).padding(22.dp), contentAlignment = Alignment.Center) {
            Text(question?.question ?: "Yönetim panelinden yarışmayı başlatın", color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 37.sp)
        }
        Box(Modifier.size(154.dp).background(Color(0xFF030A18), RoundedCornerShape(100.dp)).border(5.dp, if (seconds <= 10) Red else Cyan, RoundedCornerShape(100.dp)), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(seconds.toString(), color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Black); Text("SANİYE", color = Gold, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(12.dp))
        Text(announcement, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().background(Color(0xFF651629), RoundedCornerShape(16.dp)).padding(16.dp))
        if (reveal) Text("DOĞRU CEVAP: ${question?.answer ?: "—"}", color = Green, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Pause, null); Text("Duraklat") }
            Button(onClick = onReveal, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Green)) { Text("Cevabı göster") }
            Button(onClick = onNext, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Gold)) { Text("Sonraki") }
        }
        }
    }
}

@Composable private fun BankScreen(items: List<QuizQuestion>, onBack: () -> Unit, onAdd: (String,String,String,String) -> Unit, onDelete: (Long) -> Unit, onImport: () -> Unit) {
    var category by remember { mutableStateOf("Genel Kültür") }; var difficulty by remember { mutableStateOf("Orta") }; var q by remember { mutableStateOf("") }; var a by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Gold) }; Text("SORU BANKASI  •  ${items.size}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp) }
        PanelCard {
            Text("Yeni soru ekle", color = Gold, fontWeight = FontWeight.Bold)
            Field("Kategori", category) { category = it }; Field("Zorluk", difficulty) { difficulty = it }; Field("Soru", q) { q = it }; Field("Doğru cevap", a) { a = it }
            ArenaButton("SORUYU KAYDET", Green, { if (q.isNotBlank() && a.isNotBlank()) { onAdd(category, difficulty, q, a); q = ""; a = "" } }, Icons.Default.Add)
            Spacer(Modifier.height(8.dp)); OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.UploadFile, null); Text("CSV / Excel uyumlu dosya içe aktar") }
            Text("CSV sütun sırası: kategori,soru,cevap (başlık satırı ile).", color = Color.Gray, fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.id }) { item ->
                Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(item.question, color = Color.White, fontWeight = FontWeight.SemiBold); Text("${item.category} • ${item.difficulty} • ${item.answer}", color = Gold, fontSize = 12.sp) }
                    IconButton(onClick = { onDelete(item.id) }) { Icon(Icons.Default.Delete, null, tint = Red) }
                }
            }
        }
    }
}

@Composable private fun Field(label: String, value: String, onValue: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) { Text(label, color = Color.LightGray, fontSize = 12.sp); BasicTextField(value, onValue, Modifier.fillMaxWidth().background(Color(0xFF061024), RoundedCornerShape(9.dp)).padding(12.dp), textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp), decorationBox = { inner -> if (value.isEmpty()) Text(label, color = Color.Gray); inner() }) }
}

@Composable private fun AiScreen(info: String, onBack: () -> Unit, onInfo: (String) -> Unit) {
    var category by remember { mutableStateOf("Genel Kültür") }; var difficulty by remember { mutableStateOf("Orta") }; var amount by remember { mutableStateOf("20") }
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Gold) }; Text("YAPAY ZEKÂ SORU MERKEZİ", color = Color.White, fontWeight = FontWeight.Bold) }
        PanelCard {
            Text("AI ile soru üretimi", color = Purple, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Kategori, zorluk ve soru sayısını seç. Üretilen sorular onayından sonra bankaya kaydedilecek.", color = Color.LightGray)
            Field("Kategori", category) { category = it }; Field("Zorluk (Kolay / Orta / Zor)", difficulty) { difficulty = it }; Field("Soru adedi", amount) { amount = it }
            ArenaButton("SORU ÜRETİMİ İÇİN SUNUCUYU HAZIRLA", Purple, { onInfo("AI arayüzü hazır. Gerçek üretim için güvenli bir backend ve sunucu adresi/API yapılandırması gerekiyor. API anahtarı APK içine konulmayacak. Henüz dış API çağrısı yapılmıyor.") }, Icons.Default.AutoAwesome)
        }
        Text(info, color = Gold, fontSize = 13.sp)
        Text("Güvenlik: OpenAI API anahtarı uygulamaya gömülmez. Sunucu tarafında saklanır. API kullanımı ayrıca ücretlendirilebilir.", color = Color.Gray, fontSize = 12.sp)
    }
}

@Composable private fun SettingsScreen(duration: Int, announcement: String, onBack: () -> Unit, onDuration: (Int) -> Unit, onAnnouncement: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Gold) }; Text("YARIŞMA AYARLARI", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp) }
        PanelCard {
            Text("Soru süresi", color = Gold, fontWeight = FontWeight.Bold); Text("$duration saniye", color = Color.White, fontSize = 23.sp)
            Slider(value = duration.toFloat(), onValueChange = { onDuration(it.toInt()) }, valueRange = 10f..90f, steps = 15)
            Text("Yorum duyurusu", color = Gold, fontWeight = FontWeight.Bold); Field("Ekranda gösterilecek metin", announcement, onAnnouncement)
        }
        PanelCard { Text("Ses sistemi", color = Gold, fontWeight = FontWeight.Bold); Text("Yarışma sahnesinde özgün, uygulama içinde üretilmiş atmosfer müziği döngüde çalar. Geri sayım uyarıları ayrıca verilir. Doğru cevapta kısa kutlama tonu çalar. Ses seviyesi ve sahne müziği ayarları sonraki sürümde genişletilebilir.", color = Color.LightGray) }
    }
}
