package id.mototrack.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

private val Blue = Color(0xFF2563EB)
private val Green = Color(0xFF16A34A)
private val MutedLight = Color(0xFF64748B)
private val MutedDark = Color(0xFF9AAAC0)

class MainActivity : ComponentActivity() {
    private var pendingAction: String? = null
    private var notificationAccessState by mutableStateOf(false)
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val action = pendingAction; pendingAction = null
        if (ok && action != null) startTracking(action)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notificationAccessState = isNotificationAccessEnabled()
        setContent {
            MotoTrackScreen(
                onStart = { ensurePermissions(TrackingService.ACTION_START) },
                onStartOrder = { ensurePermissions(TrackingService.ACTION_START_ORDER) },
                onArmOrder = { ensurePermissions(TrackingService.ACTION_ARM_ORDER) },
                onDisarmOrder = { send(TrackingService.ACTION_DISARM_ORDER) },
                onPauseTrip = { send(TrackingService.ACTION_PAUSE) },
                onResumeTrip = { send(TrackingService.ACTION_RESUME) },
                onFinish = { send(TrackingService.ACTION_FINISH) },
                onNotificationSettings = { startActivity(GojekNotificationListener.settingsIntent(this)) },
                notificationEnabled = notificationAccessState
            )
        }
    }
    override fun onResume() { super.onResume(); notificationAccessState = isNotificationAccessEnabled() }
    private fun ensurePermissions(action: String) {
        val req = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) req += Manifest.permission.POST_NOTIFICATIONS
        val missing = req.filter { ContextCompat.checkSelfPermission(this,it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) startTracking(action) else { pendingAction=action; permissionLauncher.launch(missing.toTypedArray()) }
    }
    private fun startTracking(action:String) = ContextCompat.startForegroundService(this,Intent(this,TrackingService::class.java).setAction(action))
    private fun send(action:String) { startService(Intent(this,TrackingService::class.java).setAction(action)) }
    private fun isNotificationAccessEnabled():Boolean {
        val enabled=android.provider.Settings.Secure.getString(contentResolver,"enabled_notification_listeners") ?: return false
        return enabled.contains(packageName)
    }
}

@Composable
private fun MotoTrackScreen(
    onStart:()->Unit,onStartOrder:()->Unit,onArmOrder:()->Unit,onDisarmOrder:()->Unit,onPauseTrip:()->Unit,onResumeTrip:()->Unit,onFinish:()->Unit,
    onNotificationSettings:()->Unit,notificationEnabled:Boolean
) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val todayInputKey = TripStore.todayKey()
    val dataPrefs = TripStore.prefs(context)
    if (dataPrefs.getString("daily_input_date", "") != todayInputKey) {
        dataPrefs.edit().putString("daily_input_date", todayInputKey).putString("daily_income", "").putString("daily_fuel_liters", "").apply()
    }
    var snapshot by remember { mutableStateOf(TripStore.read(context)) }
    var history by remember { mutableStateOf(TripStore.history(context)) }
    var themeMode by remember { mutableStateOf(TripStore.themeMode(context)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var incomeText by remember { mutableStateOf(TripStore.prefs(context).getString("daily_income","") ?: "") }
    var fuelText by remember { mutableStateOf(TripStore.prefs(context).getString("daily_fuel_liters","") ?: "") }
    var fuelPriceText by remember { mutableStateOf(TripStore.prefs(context).getString("fuel_price","10000") ?: "10000") }
    var acceptKeywords by remember { mutableStateOf(TripStore.prefs(context).getString("order_accept_keywords","order diterima,pesanan diterima,perjalanan dimulai") ?: "") }
    var finishKeywords by remember { mutableStateOf(TripStore.prefs(context).getString("order_finish_keywords","order selesai,pesanan selesai,perjalanan selesai") ?: "") }
    var orderArmed by remember { mutableStateOf(TripStore.prefs(context).getBoolean("order_armed",false)) }
    var showReplay by remember { mutableStateOf<TripRecord?>(null) }
    var showFuelPurchase by remember { mutableStateOf(false) }
    var purchaseLiters by remember { mutableStateOf("") }
    var purchaseAmount by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while(true) { snapshot=TripStore.read(context); history=TripStore.history(context); now=System.currentTimeMillis(); delay(1000) } }
    val isDark=when(themeMode){"LIGHT"->false;"DARK"->true;else->java.time.LocalTime.now().let{it.hour>=18||it.hour<6}}
    val scheme=if(isDark) darkColorScheme(primary=Blue,background=Color(0xFF090F1B),surface=Color(0xFF121D2D)) else lightColorScheme(primary=Blue,background=Color(0xFFF4F7FB),surface=Color.White)
    val muted=if(isDark) MutedDark else MutedLight
    val todayKey=TripStore.dateKey(now)
    val todayTrips=history.filter { if(it.endMs>0) TripStore.dateKey(it.endMs)==todayKey else it.dateLabel.startsWith(TripStore.todayLabel()) }
    val todayOrderKm=todayTrips.filter{it.kind=="ORDER"}.sumOf{it.distanceKm}
    val todayNonOrderKm=todayTrips.filter{it.kind!="ORDER"}.sumOf{it.distanceKm}
    val todayKm=todayOrderKm+todayNonOrderKm
    val todaySeconds=todayTrips.sumOf{it.durationSec}
    val todayOrders=todayTrips.count{it.kind=="ORDER"}
    val income=incomeText.replace(",","").toDoubleOrNull()?:0.0
    val liters=fuelText.replace(",",".").toDoubleOrNull()?:0.0
    val fuelPrice=fuelPriceText.replace(",","").toDoubleOrNull()?:10000.0
    val fuelCost=liters*fuelPrice
    val efficiency=if(liters>0) todayKm/liters else 0.0
    val weekStart=now-6L*24*60*60*1000
    val weekTrips=history.filter{it.endMs>=weekStart && it.endMs<=now}
    val monthStart=now-29L*24*60*60*1000
    val monthTrips=history.filter{it.endMs>=monthStart && it.endMs<=now}
    MaterialTheme(colorScheme=scheme) {
        Surface(Modifier.fillMaxSize(),color=scheme.background) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp),contentPadding=PaddingValues(top=22.dp,bottom=36.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                item {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("MOTOTRACK",fontWeight=FontWeight.Black,letterSpacing=2.sp,fontSize=21.sp); Text("FUEL · GPS · JOURNEY REPLAY",color=muted,fontSize=11.sp) }
                        Text(if(snapshot.gpsFix) "● GPS FIX" else "● GPS",color=if(snapshot.gpsFix) Green else muted,fontSize=11.sp)
                    }
                }
                item { Card(shape=RoundedCornerShape(18.dp)) { Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("SMART THEME",fontSize=11.sp,fontWeight=FontWeight.Bold,color=muted)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) { listOf("AUTO","LIGHT","DARK").forEachIndexed{i,m->SegmentedButton(selected=themeMode==m,onClick={themeMode=m;TripStore.setThemeMode(context,m)},shape=SegmentedButtonDefaults.itemShape(i,3)){Text(when(m){"AUTO"->"Otomatis";"LIGHT"->"Terang";else->"Malam"})}} }
                    Text(if(themeMode=="AUTO") "Otomatis: terang 06.00–17.59 · malam 18.00–05.59" else "Mode manual aktif",fontSize=11.sp,color=muted)
                } } }
                item { Card(shape=RoundedCornerShape(22.dp)) { Column(Modifier.fillMaxWidth().padding(18.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text("KECEPATAN SEKARANG",fontSize=11.sp,color=muted,letterSpacing=1.sp)
                    Row(verticalAlignment=Alignment.Bottom){Text(snapshot.speedKmh.toInt().toString(),fontSize=64.sp,fontWeight=FontWeight.Bold);Text(" km/j",color=muted,modifier=Modifier.padding(bottom=12.dp))}
                    HorizontalDivider(); Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){Metric("TRIP AKTIF",String.format(Locale.US,"%.2f km",snapshot.tripKm));Metric("ODOMETER",String.format(Locale.US,"%.2f km",snapshot.odometerKm))}
                    Spacer(Modifier.height(10.dp));Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){Metric("RATA-RATA",String.format(Locale.US,"%.1f km/j",snapshot.averageKmh));Metric("MAKSIMUM",String.format(Locale.US,"%.1f km/j",snapshot.maxKmh))}
                } } }
                item { Card(shape=RoundedCornerShape(18.dp)) { Column(Modifier.fillMaxWidth().padding(15.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    Text("GPS & ORDER TRACKING",fontWeight=FontWeight.Bold)
                    Text(when(snapshot.status){"RUNNING"->if(TripStore.prefs(context).getBoolean("order_mode",false)) "Sedang merekam order" else "Trip GPS sedang direkam";"PAUSED"->"Perekaman dijeda";else->"Tidak ada perjalanan aktif"},color=muted)
                    Text("Durasi ${formatDuration(snapshot.durationSec)} · Akurasi ${if(snapshot.accuracyM>0) "${snapshot.accuracyM.toInt()} m" else "--"}",fontSize=12.sp,color=muted)
                    if(snapshot.status=="RUNNING") Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedButton(onClick=onPauseTrip,modifier=Modifier.weight(1f)){Text("PAUSE")};Button(onClick=onFinish,modifier=Modifier.weight(1f)){Text("SELESAI")}}
                    else if(snapshot.status=="PAUSED") Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(onClick=onResumeTrip,modifier=Modifier.weight(1f)){Text("LANJUTKAN")};Button(onClick=onFinish,modifier=Modifier.weight(1f)){Text("SELESAI")}}
                    else Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(onClick=onStart,modifier=Modifier.weight(1f)){Text("MULAI TRIP")};Button(onClick=onStartOrder,modifier=Modifier.weight(1f)){Text("MULAI ORDER")}}
                    HorizontalDivider(); Text("Deteksi order otomatis",fontWeight=FontWeight.SemiBold)
                    Row(verticalAlignment=Alignment.CenterVertically){Text(if(notificationEnabled) "Akses notifikasi aktif" else "Akses notifikasi belum aktif",color=if(notificationEnabled) Green else Color(0xFFD97706),fontSize=12.sp,modifier=Modifier.weight(1f));TextButton(onClick=onNotificationSettings){Text(if(notificationEnabled) "Pengaturan" else "Aktifkan")}}
                    Button(onClick={if(orderArmed){onDisarmOrder();orderArmed=false}else{onArmOrder();orderArmed=true;TripStore.prefs(context).edit().putBoolean("order_armed",true).apply()}},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=if(orderArmed) Color(0xFFB45309) else Blue)){Text(if(orderArmed) "MATIKAN AUTO RECORD ORDER" else "AKTIFKAN AUTO RECORD ORDER")}
                    OutlinedTextField(acceptKeywords,{acceptKeywords=it;TripStore.prefs(context).edit().putString("order_accept_keywords",it).apply()},label={Text("Kata kunci order diterima (pisahkan koma)")},modifier=Modifier.fillMaxWidth(),minLines=1)
                    OutlinedTextField(finishKeywords,{finishKeywords=it;TripStore.prefs(context).edit().putString("order_finish_keywords",it).apply()},label={Text("Kata kunci order selesai (pisahkan koma)")},modifier=Modifier.fillMaxWidth(),minLines=1)
                    Text("Deteksi memakai kata kunci notifikasi. Format notifikasi Gojek dapat berbeda menurut versi/aplikasi; uji dan sesuaikan kata kunci. Tombol MULAI ORDER dan SELESAI tetap tersedia sebagai cadangan.",fontSize=10.sp,color=muted)
                } } }
                item { Card(shape=RoundedCornerShape(18.dp)) { Column(Modifier.fillMaxWidth().padding(15.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically){Text("FUEL MANAGEMENT",fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));Text("Pertalite",color=muted,fontSize=11.sp)}
                    OutlinedTextField(incomeText,{incomeText=it;TripStore.prefs(context).edit().putString("daily_income",it).apply()},label={Text("Pendapatan Gojek hari ini (Rp)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(fuelText,{fuelText=it;TripStore.prefs(context).edit().putString("daily_fuel_liters",it).apply()},label={Text("BBM benar-benar terpakai hari ini (liter)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(fuelPriceText,{fuelPriceText=it;TripStore.prefs(context).edit().putString("fuel_price",it).apply()},label={Text("Harga BBM per liter (Rp)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedButton(onClick={showFuelPurchase=true},modifier=Modifier.fillMaxWidth()){Text("CATAT PEMBELIAN BBM")}
                    val purchaseRows=(TripStore.prefs(context).getString("fuel_purchases","")?:"").lines().filter{it.isNotBlank()}.takeLast(3).reversed()
                    if(purchaseRows.isNotEmpty()) { Text("PEMBELIAN TERAKHIR",fontSize=10.sp,fontWeight=FontWeight.Bold,color=muted); purchaseRows.forEach { row -> val parts=row.split(","); if(parts.size>=3) Text("${String.format(Locale.US,"%.2f",parts[1].toDoubleOrNull()?:0.0)} L · ${rupiah(parts[2].toDoubleOrNull()?:0.0)}",fontSize=11.sp,color=muted) } }
                    Text("Pembelian BBM dicatat terpisah dari BBM yang benar-benar terpakai. Untuk km/L akurat, gunakan pengukuran full-to-full dan masukkan liter terpakai.",fontSize=10.sp,color=muted)
                } } }
                item { Card(shape=RoundedCornerShape(18.dp)) { Column(Modifier.fillMaxWidth().padding(15.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text("DAILY JOURNEY RESULT",fontWeight=FontWeight.Bold);Text(TripStore.todayLabel(),fontSize=12.sp,color=muted)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Metric("TOTAL KM",String.format(Locale.US,"%.2f km",todayKm));Metric("DURASI",formatDuration(todaySeconds));Metric("ORDER",todayOrders.toString())}
                    HorizontalDivider();ResultLine("Jarak perjalanan order",String.format(Locale.US,"%.2f km",todayOrderKm),muted);ResultLine("Jarak non-order / trip lain",String.format(Locale.US,"%.2f km",todayNonOrderKm),muted)
                    Text("${String.format(Locale.US,"%.2f",efficiency)} km/L",fontSize=27.sp,fontWeight=FontWeight.Bold,color=Green);Text("Efisiensi BBM · ${String.format(Locale.US,"%.2f",todayKm)} km ÷ ${String.format(Locale.US,"%.2f",liters)} L",fontSize=11.sp,color=muted)
                    ResultLine("Pendapatan",rupiah(income),muted);ResultLine("Biaya BBM",rupiah(fuelCost),muted);ResultLine("Pendapatan setelah BBM",rupiah(income-fuelCost),Green,true)
                    HorizontalDivider();Text("EFISIENSI HISTORIS",fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                    val wkKm=weekTrips.sumOf{it.distanceKm};val moKm=monthTrips.sumOf{it.distanceKm}
                    ResultLine("7 hari · jarak",String.format(Locale.US,"%.1f km",wkKm),muted);ResultLine("30 hari · jarak",String.format(Locale.US,"%.1f km",moKm),muted)
                    Text("Rasio mingguan/bulanan memerlukan total liter terpakai pada periode yang sama; saat ini liter harian diinput manual agar tidak mencampur data periode.",fontSize=10.sp,color=muted)
                    OutlinedButton(onClick={shareCsv(context,history)},modifier=Modifier.fillMaxWidth()){Text("EKSPOR RIWAYAT CSV")}
                } } }
                item { Row(verticalAlignment=Alignment.CenterVertically){Text("RIWAYAT PERJALANAN",fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));Text("${history.size} tersimpan",fontSize=11.sp,color=muted)} }
                if(history.isEmpty()) item { Text("Belum ada perjalanan tersimpan.",color=muted,fontSize=13.sp) }
                else items(history) { trip -> Card(shape=RoundedCornerShape(14.dp)) { Row(Modifier.fillMaxWidth().padding(13.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(if(trip.kind=="ORDER") "ORDER · ${trip.dateLabel}" else "TRIP · ${trip.dateLabel}",fontWeight=FontWeight.SemiBold);Text("${formatDuration(trip.durationSec)} · ${trip.averageKmh.toInt()} km/j · ${trip.route.size} titik GPS",fontSize=11.sp,color=muted)};Column(horizontalAlignment=Alignment.End){Text(String.format(Locale.US,"%.2f km",trip.distanceKm),fontWeight=FontWeight.Bold,color=Blue);TextButton(onClick={showReplay=trip},enabled=trip.route.size>=2){Text("REPLAY")}}} } }
                item { Text("MotoTrack 2.0.0 · Data disimpan lokal di perangkat.",fontSize=10.sp,color=muted) }
            }
        }
    }
    if(showReplay!=null) MapReplayDialog(showReplay!!,{showReplay=null})
    if(showFuelPurchase) AlertDialog(onDismissRequest={showFuelPurchase=false},title={Text("Catat pembelian BBM")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(purchaseLiters,{purchaseLiters=it},label={Text("Liter dibeli")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal));OutlinedTextField(purchaseAmount,{purchaseAmount=it},label={Text("Total pembayaran (Rp)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))}},confirmButton={TextButton(onClick={val l=purchaseLiters.replace(",",".").toDoubleOrNull()?:0.0;val a=purchaseAmount.replace(",","").toDoubleOrNull()?:0.0;if(l>0&&a>=0){TripStore.prefs(context).edit().putString("fuel_purchases",(TripStore.prefs(context).getString("fuel_purchases","")?:"")+"${System.currentTimeMillis()},$l,$a\n").apply();purchaseLiters="";purchaseAmount="";showFuelPurchase=false}}){Text("SIMPAN")}},dismissButton={TextButton(onClick={showFuelPurchase=false}){Text("BATAL")}})
}

@Composable private fun ReplayDialog(trip:TripRecord,onDismiss:()->Unit){
    var playing by remember{mutableStateOf(false)};var speed by remember{mutableFloatStateOf(1f)};val progress= remember{Animatable(0f)};val scope= rememberCoroutineScope()
    LaunchedEffect(playing,speed){if(playing){val duration=(max(1L,trip.durationSec)*1000L/speed).toInt().coerceAtLeast(1000);progress.animateTo(1f,tween(durationMillis=duration));playing=false}}
    AlertDialog(onDismissRequest=onDismiss,title={Text("Journey Replay")},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text("${String.format(Locale.US,"%.2f km",trip.distanceKm)} · ${formatDuration(trip.durationSec)}",fontSize=12.sp)
        RouteReplayCanvas(trip.route,progress.value,Modifier.fillMaxWidth().height(230.dp))
        Slider(value=progress.value,onValueChange={value->playing=false;scope.launch{progress.snapTo(value)}},valueRange=0f..1f)
        Row(verticalAlignment=Alignment.CenterVertically){Button(onClick={if(progress.value>=1f) {playing=false;scope.launch{progress.snapTo(0f)}};playing=!playing}){Text(if(playing) "PAUSE" else "PLAY")};Spacer(Modifier.width(12.dp));Text("Kecepatan",fontSize=12.sp);Spacer(Modifier.width(8.dp));listOf(1f,2f,4f,8f).forEach{v->TextButton(onClick={speed=v}){Text("${v.toInt()}x",fontWeight=if(speed==v) FontWeight.Bold else FontWeight.Normal)}}}
        Text("Replay memakai jejak GPS yang tersimpan. Tampilan ini adalah peta rute skematis, bukan peta jalan berubin.",fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }},confirmButton={TextButton(onClick=onDismiss){Text("TUTUP")}})
}

@Composable private fun RouteReplayCanvas(points:List<RoutePoint>,progress:Float,modifier:Modifier=Modifier){
    val replayBackground = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.background(replayBackground,RoundedCornerShape(12.dp)).padding(12.dp)){
        if(points.size<2)return@Canvas
        val minLat=points.minOf{it.lat};val maxLat=points.maxOf{it.lat};val minLon=points.minOf{it.lon};val maxLon=points.maxOf{it.lon}
        val latSpan=(maxLat-minLat).coerceAtLeast(0.00001);val lonSpan=(maxLon-minLon).coerceAtLeast(0.00001)
        fun pos(p:RoutePoint):Offset{val x=((p.lon-minLon)/lonSpan).toFloat()*size.width;val y=(1-(p.lat-minLat)/latSpan).toFloat()*size.height;return Offset(x,y)}
        val path=Path();points.forEachIndexed{i,p->val o=pos(p);if(i==0)path.moveTo(o.x,o.y)else path.lineTo(o.x,o.y)}
        drawPath(path,Color(0xFF94A3B8),style=androidx.compose.ui.graphics.drawscope.Stroke(width=7f,cap=StrokeCap.Round))
        val count=(progress*(points.size-1)).toInt().coerceIn(0,points.size-1);val active=Path();for(i in 0..count){val o=pos(points[i]);if(i==0)active.moveTo(o.x,o.y)else active.lineTo(o.x,o.y)}
        drawPath(active,Color(0xFF2563EB),style=androidx.compose.ui.graphics.drawscope.Stroke(width=8f,cap=StrokeCap.Round))
        val start=pos(points.first());val end=pos(points.last());val current=pos(points[count]);drawCircle(Color(0xFF16A34A),9f,start);drawCircle(Color(0xFFDC2626),9f,end);drawCircle(Color(0xFF2563EB),11f,current);drawCircle(Color.White,4f,current)
    }
}

@Composable private fun Metric(label:String,value:String){Column(horizontalAlignment=Alignment.CenterHorizontally){Text(label,fontSize=9.sp,color=MaterialTheme.colorScheme.onSurfaceVariant,letterSpacing=.4.sp);Text(value,fontSize=13.sp,fontWeight=FontWeight.Bold)}}
@Composable private fun ResultLine(label:String,value:String,color:Color,bold:Boolean=false){Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(label,fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant);Text(value,fontSize=13.sp,color=color,fontWeight=if(bold)FontWeight.Bold else FontWeight.Medium)}}
private fun rupiah(v:Double)="Rp"+String.format(Locale("id","ID"),"%,.0f",v)
private fun formatDuration(s:Long):String{val h=s/3600;val m=(s%3600)/60;val sec=s%60;return if(h>0)"%dj %02dm".format(h,m) else "%02dm %02ds".format(m,sec)}
private fun shareCsv(context:android.content.Context,records:List<TripRecord>){val csv=buildString{append("date,type,distance_km,duration_seconds,average_kmh,gps_points\n");records.forEach{append("\"${it.dateLabel}\",${it.kind},${it.distanceKm},${it.durationSec},${it.averageKmh},${it.route.size}\n")}};val i=Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_TEXT,csv).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);context.startActivity(Intent.createChooser(i,"Bagikan CSV riwayat MotoTrack").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
