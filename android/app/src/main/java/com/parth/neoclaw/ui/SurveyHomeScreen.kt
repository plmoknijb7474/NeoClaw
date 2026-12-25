package com.parth.neoclaw.ui

import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.parth.neoclaw.engine.AgentOrchestrator
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

private data class ProfileField(val key: String, val label: String, val hint: String = "", val numeric: Boolean = false)
private val personalFields = listOf(
 ProfileField("age","Age","Your age",true),
 ProfileField("birth","Date / Year of Birth","e.g. 2007"),
 ProfileField("marital","Spouse / Marital Status","e.g. Single, Married"),
 ProfileField("household","Household Size","Number of people",true),
 ProfileField("personal_income","Personal Annual Income (Before Taxes)","Amount and currency"),
 ProfileField("household_income","Total Household Annual Income (Before Taxes)","Amount and currency"),
 ProfileField("zip","ZIP / Postal Code","Postal code"),
 ProfileField("state","State / Region","State or region"),
 ProfileField("country","Country","Country"),
 ProfileField("ethnicity","Race / Ethnicity (Optional, Self-Declared)","Only if you choose to provide it")
)
private val workFields = listOf(
 ProfileField("occupation","Occupation / Work Type","Your occupation"),
 ProfileField("company","Company Name","Company or employer"),
 ProfileField("specialization","Job Specialization / Role","Your role"),
 ProfileField("employees","Number of Employees","Company size",true),
 ProfileField("revenue","Company Annual Revenue","Amount and currency")
)
private val vehicleFields = listOf(
 ProfileField("car_owned","Car Ownership","Yes / No"),
 ProfileField("car_model","Car Make and Model","Make and model, if applicable")
)
private val familyFields = listOf(
 ProfileField("family_ages","Family Members' Ages","Only details you know"),
 ProfileField("family_nationalities","Family Members' Nationalities","Only details you know"),
 ProfileField("family_genders","Family Members' Genders","Only details you know")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SurveyHomeScreen(orchestrator: AgentOrchestrator, onBack: () -> Unit, onViewResult: (String) -> Unit = {}) {
 val context= LocalContext.current
 val cs= MaterialTheme.colorScheme
 val prefs= remember { encryptedSurveyPrefs(context) }
 val fields=personalFields+workFields+vehicleFields+familyFields
 val values= remember {
  mutableStateMapOf<String,String>().apply {
   fields.forEach { put(it.key,prefs.getString(it.key,"") ?: "") }
   put("survey_url",prefs.getString("survey_url","") ?: "")
  }
 }
 var saved by remember { mutableStateOf(false) }
 var apiKeyInput by remember { mutableStateOf("") }
 var apiKeyAdded by remember { mutableStateOf(orchestrator.llmService.hasAPIKey) }
 var browser by remember { mutableStateOf<WebView?>(null) }
 var requestedUrl by remember { mutableStateOf("") }
 var browserReady by remember { mutableStateOf(false) }
 var captchaPaused by remember { mutableStateOf(false) }
 var activity by remember { mutableStateOf(listOf("Ready — add a survey URL to begin.")) }
 var profileStage by remember { mutableStateOf("Waiting for survey") }
 var eligibilityStage by remember { mutableStateOf("Waiting for survey") }
 var pageNumber by remember { mutableIntStateOf(0) }
 var surveyOutcome by remember { mutableStateOf("Pending") }
 var currentPageTitle by remember { mutableStateOf("Not loaded") }
 var currentPageUrl by remember { mutableStateOf("") }
 var currentQuestion by remember { mutableStateOf("Waiting for page") }
 var nextButtonLabel by remember { mutableStateOf("Not found") }
 var pageLoading by remember { mutableStateOf(false) }
 var autoAdvance by remember { mutableStateOf(true) }
 var lastProcessedUrl by remember { mutableStateOf("") }
 var lastSiteMessage by remember { mutableStateOf("No result message detected") }
 fun logEvent(message: String) { val stamp=SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()); activity=(activity + "$stamp  $message").takeLast(80) }
 Scaffold(
  containerColor=cs.background,
  topBar={ TopAppBar(title={Text("Survey Assistant",fontWeight=FontWeight.Bold)},navigationIcon={IconButton(onClick=onBack){Icon(Icons.Default.ArrowBack,"Back")}},colors=TopAppBarDefaults.topAppBarColors(containerColor=cs.background)) }
 ) { inset ->
  Column(Modifier.fillMaxSize().padding(inset).verticalScroll(rememberScrollState()).imePadding().padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
   Surface(color=cs.primaryContainer,shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth()) {
    Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
     Icon(Icons.Default.Assignment,null,tint=cs.onPrimaryContainer); Spacer(Modifier.width(12.dp))
     Column { Text("Start a survey",fontSize=19.sp,fontWeight=FontWeight.Bold,color=cs.onPrimaryContainer); Text("Paste the survey link and review your profile.",fontSize=13.sp,color=cs.onPrimaryContainer) }
    }
   }
   OutlinedTextField(values["survey_url"].orEmpty(),{values["survey_url"]=it;saved=false},Modifier.fillMaxWidth(),label={Text("Survey URL")},placeholder={Text("https://...")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri),shape=RoundedCornerShape(14.dp))
   Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=cs.surface)) {
    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
     Row(verticalAlignment=Alignment.CenterVertically) { Icon(Icons.Default.Key,null,tint=cs.primary); Spacer(Modifier.width(8.dp)); Text("API Key",fontWeight=FontWeight.Bold,fontSize=17.sp) }
     OutlinedTextField(value=apiKeyInput,onValueChange={apiKeyInput=it},modifier=Modifier.fillMaxWidth(),label={Text("Enter API Key")},placeholder={Text("Paste your key")},singleLine=true,visualTransformation=PasswordVisualTransformation(),shape=RoundedCornerShape(12.dp))
     Button(onClick={
      val key=apiKeyInput.trim()
      if(key.isNotEmpty()) {
       orchestrator.secureStorage.save(orchestrator.llmService.activeProvider.keychainKey,key)
       apiKeyInput=""
       apiKeyAdded=true
      }
     },enabled=apiKeyInput.isNotBlank(),modifier=Modifier.fillMaxWidth()) {
      Icon(Icons.Default.Add,null); Spacer(Modifier.width(6.dp)); Text("Add")
     }
     Text(if(apiKeyAdded)"A key is saved for the configured connection." else "Add a key for the connection configured in the app.",fontSize=12.sp,color=cs.onSurfaceVariant)
    }
   }
   Row(horizontalArrangement=Arrangement.spacedBy(10.dp),modifier=Modifier.fillMaxWidth()) {
    Button(onClick={
     val url=values["survey_url"].orEmpty().trim()
     if(url.startsWith("https://")) {
      requestedUrl=url
      pageNumber=0
      profileStage="Waiting for page analysis"
      eligibilityStage="Waiting"
      logEvent("Survey opened — تم فتح رابط الاستبيان")
      browser?.loadUrl(url)
      browserReady=true
      captchaPaused=false
      surveyOutcome="Pending"
      logEvent("Opening survey page")
     } else logEvent("Please enter a valid HTTPS survey URL")
    },modifier=Modifier.weight(1f)) { Icon(Icons.Default.PlayArrow,null); Spacer(Modifier.width(6.dp)); Text("Open Survey") }
   }
   if(browserReady) {
    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp)) {
     Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
      Text("Survey Browser",fontWeight=FontWeight.Bold)
      AndroidView(factory={ ctx ->
       WebView(ctx).apply {
        settings.javaScriptEnabled=true
        settings.domStorageEnabled=true
        webChromeClient=WebChromeClient()
        webViewClient=object:WebViewClient() {
         override fun onPageStarted(view:WebView,url:String,favicon:android.graphics.Bitmap?) {
          super.onPageStarted(view,url,favicon)
          pageLoading=true
          currentPageUrl=url
         }
         override fun onPageFinished(view:WebView,url:String) {
          super.onPageFinished(view,url)
          pageLoading=false
          pageNumber += 1
          currentPageTitle=view.title ?: "Untitled page"
          currentPageUrl=url
          currentQuestion="Page loaded; checking visible form fields"
          logEvent("Page $pageNumber loaded: ${view.title ?: url}")
          val js = "(function(){var t=(document.body&&document.body.innerText)||'';var visible=function(e){return !!(e.offsetWidth||e.offsetHeight||e.getClientRects().length)};var label=function(e){return (e.innerText||e.textContent||e.getAttribute('aria-label')||'').trim().replace(/\\s+/g,' ').toLowerCase()};var controls=[...document.querySelectorAll('input,textarea,select')].filter(visible);var buttons=[...document.querySelectorAll('button,a,[role=button]')].filter(e=>visible(e)&&!e.disabled&&e.getAttribute('aria-disabled')!=='true');var next=buttons.find(e=>/^(next|continue|next page|continue to next|proceed)$/.test(label(e)));var challenge=document.querySelector('iframe[src*="captcha" i], [class*="captcha" i], [id*="captcha" i], textarea[name*="captcha" i]');var captcha=!!challenge||/verify you are human|prove you are human|complete the captcha|security challenge/i.test(t);return JSON.stringify({captcha:captcha,next:!!next,nextLabel:next?label(next):'Not found',count:controls.length,done:/thank you for completing|survey completed|successfully submitted/i.test(t),rejected:/screened out|not eligible|you do not qualify|disqualified/i.test(t)})})()"
          view.evaluateJavascript(js) { raw ->
           val result=raw.orEmpty()
           captchaPaused=result.contains("\\"captcha\\":true")
           val hasNext=result.contains("\\"next\\":true")
           nextButtonLabel=if(hasNext) "Next / Continue" else "Not found"
           val count=Regex("\\"count\\":(\\d+)").find(result)?.groupValues?.getOrNull(1)
           currentQuestion=count?.let { "$it visible form fields" } ?: "Page scanned"
           if(captchaPaused) logEvent("CAPTCHA detected — paused for manual completion")
           if(result.contains("\\"done\\":true")) { surveyOutcome="Site reported completion"; lastSiteMessage="Completion message displayed by the website"; logEvent(lastSiteMessage) }
           else if(result.contains("\\"rejected\\":true")) { surveyOutcome="Site reported screening out"; lastSiteMessage="Ineligibility message displayed by the website"; logEvent(lastSiteMessage) }
           if(hasNext && autoAdvance && !captchaPaused) {
            logEvent("Next / Continue detected")
            view.evaluateJavascript("(function(){var n=function(e){return (e.innerText||e.value||e.getAttribute('aria-label')||'').trim().toLowerCase()};var a=[...document.querySelectorAll('button,a,[role=button]')].filter(e=>(e.offsetWidth||e.offsetHeight||e.getClientRects().length)&&!e.disabled&&e.getAttribute('aria-disabled')!=='true');var x=a.find(e=>/^(next|continue|next page|continue to next|proceed)$/.test(n(e)));if(x){x.click();return 'moved'}return 'none'})()") { clicked ->
             if(clicked?.contains("moved")==true) logEvent("Advanced using ordinary Next / Continue")
            }
           }
          }
         }
        }
        browser=this
       }
      },modifier=Modifier.fillMaxWidth().height(440.dp),update={ view ->
       if(browser!==view) browser=view
       if(requestedUrl.isNotBlank() && view.url != requestedUrl) view.loadUrl(requestedUrl)
      })
      if(captchaPaused) {
       Text("CAPTCHA needs your attention. Solve it in this browser window, then resume.",color=cs.error,fontWeight=FontWeight.Medium)
       Button(onClick={
        captchaPaused=false
        logEvent("User resumed after CAPTCHA in the same browser session")
        browser?.evaluateJavascript("(function(){var n=function(e){return (e.innerText||e.value||e.getAttribute('aria-label')||'').trim().toLowerCase()};var a=[...document.querySelectorAll('button,a,[role=button]')].filter(e=>(e.offsetWidth||e.offsetHeight||e.getClientRects().length)&&!e.disabled&&e.getAttribute('aria-disabled')!=='true');var x=a.find(e=>/^(next|continue|next page|continue to next|proceed)$/.test(n(e)));if(x){x.click();return 'moved'}return 'waiting'})()") { result -> if(result?.contains("moved")==true) logEvent("Continued with Next / Continue after manual CAPTCHA") }
       },modifier=Modifier.fillMaxWidth()) { Icon(Icons.Default.PlayArrow,null); Spacer(Modifier.width(6.dp)); Text("Resume") }
      }
      Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=cs.surfaceVariant)) {
       Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Text("Live Agent Dashboard",fontWeight=FontWeight.Bold,fontSize=18.sp)
        Row(verticalAlignment=Alignment.CenterVertically) {
         Text(if(captchaPaused) "Paused — CAPTCHA" else if(pageLoading) "Loading page" else "Monitoring",fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
         Text("Page $pageNumber",color=cs.primary,fontWeight=FontWeight.Bold)
        }
        Text("Current page: $currentPageTitle",fontSize=13.sp)
        Text("Visible form fields: $currentQuestion",fontSize=13.sp)
        Text("Detected navigation: $nextButtonLabel",fontSize=13.sp)
        Text("Website result: $surveyOutcome",fontSize=13.sp,fontWeight=FontWeight.SemiBold)
        Text("Latest website signal: $lastSiteMessage",fontSize=12.sp,color=cs.onSurfaceVariant)
        Text("Page URL: $currentPageUrl",fontSize=11.sp,color=cs.onSurfaceVariant,maxLines=2)
        Row(verticalAlignment=Alignment.CenterVertically) {
         Text("Auto-follow Next / Continue",modifier=Modifier.weight(1f),fontSize=13.sp)
         Switch(checked=autoAdvance,onCheckedChange={autoAdvance=it;logEvent(if(it) "Auto-follow enabled" else "Auto-follow disabled")})
        }
        Text("Final Submit / Finish controls are never activated.",fontSize=11.sp,color=cs.onSurfaceVariant)
       }
      }
      Text("Survey Activity",fontWeight=FontWeight.Bold,fontSize=18.sp)
      ActivityLine("Survey opened","تم فتح رابط الاستبيان","Opened")
      ActivityLine("Page 1 — Profile",if(profileStage=="Waiting for page analysis") "بانتظار تحليل الصفحة" else "تم فتح الصفحة — تحليل الإجابات غير مفعّل بعد",profileStage)
      ActivityLine("Current page",currentPageTitle+" — "+currentPageUrl,if(pageLoading) "Loading" else "Loaded")
      Row(verticalAlignment=Alignment.CenterVertically) {
       Text("Survey result: $surveyOutcome",fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
       TextButton(onClick={onViewResult(surveyOutcome)}) { Text("View result") }
      }
      Text("Activity log",fontWeight=FontWeight.Bold)
      Column(Modifier.heightIn(max=180.dp).verticalScroll(rememberScrollState())) {
       activity.forEach { Text(it,fontSize=11.sp,color=cs.onSurfaceVariant) }
      }
      Text("The assistant does not submit the final survey. Review and submit it yourself.",fontSize=11.sp,color=cs.onSurfaceVariant)
     }
    }
   }
   SurveyProfileSection("Personal Information",personalFields,values){saved=false}
   SurveyProfileSection("Work & Company",workFields,values){saved=false}
   SurveyProfileSection("Vehicle",vehicleFields,values){saved=false}
   SurveyProfileSection("Family Information",familyFields,values){saved=false}
   Text("Enter only information you know is accurate. Unknown answers must remain blank.",color=cs.onSurfaceVariant,fontSize=12.sp)
   Button(onClick={
    prefs.edit().apply { putString("survey_url",values["survey_url"].orEmpty()); fields.forEach { putString(it.key,values[it.key].orEmpty()) } }.apply()
    saved=true
   },Modifier.fillMaxWidth().height(54.dp),shape=RoundedCornerShape(16.dp)) {
    Icon(Icons.Default.Save,null); Spacer(Modifier.width(8.dp)); Text(if(saved)"Profile Saved" else "Save Profile",fontWeight=FontWeight.Bold)
   }
   Spacer(Modifier.height(20.dp))
  }
 }
}

@Composable
private fun ActivityLine(title:String,detail:String,status:String) {
 val cs=MaterialTheme.colorScheme
 Column(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalArrangement=Arrangement.spacedBy(2.dp)) {
  Row(verticalAlignment=Alignment.CenterVertically) {
   Text(title,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
   Text(status,fontSize=11.sp,color=cs.primary)
  }
  Text(detail,fontSize=12.sp,color=cs.onSurfaceVariant)
 }
 Divider(color=cs.outlineVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SurveyResultScreen(result:String,onBack:()->Unit) {
 val cs=MaterialTheme.colorScheme
 Scaffold(topBar={TopAppBar(title={Text("Survey Result",fontWeight=FontWeight.Bold)},navigationIcon={IconButton(onClick=onBack){Icon(Icons.Default.ArrowBack,"Back")}})}) { padding ->
  Column(Modifier.fillMaxSize().padding(padding).padding(22.dp),verticalArrangement=Arrangement.spacedBy(14.dp),horizontalAlignment=Alignment.CenterHorizontally) {
   Icon(Icons.Default.Assignment,null,tint=cs.primary,modifier=Modifier.size(54.dp))
   Text("Survey result",fontSize=22.sp,fontWeight=FontWeight.Bold)
   Text(result,fontSize=19.sp,fontWeight=FontWeight.SemiBold,color=cs.primary)
   Text(when(result) {
    "Accepted" -> "The website displayed a completion message. This does not independently verify payment or reward."
    "Rejected / Screened out" -> "The website displayed an ineligibility or screening-out message."
    else -> "The website has not provided a clear acceptance or rejection signal yet. The result remains pending."
   },color=cs.onSurfaceVariant)
   OutlinedButton(onClick=onBack,modifier=Modifier.fillMaxWidth()) { Text("Back to Survey Activity") }
  }
 }
}

@Composable
private fun SurveyProfileSection(title:String,fields:List<ProfileField>,values:MutableMap<String,String>,onChanged:()->Unit) {
 val cs=MaterialTheme.colorScheme
 Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=cs.surface)) {
  Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
   Text(title,fontWeight=FontWeight.Bold,fontSize=17.sp,color=cs.onSurface)
   fields.forEach { f ->
    OutlinedTextField(value=values[f.key].orEmpty(),onValueChange={values[f.key]=it;onChanged()},modifier=Modifier.fillMaxWidth(),label={Text(f.label)},placeholder={if(f.hint.isNotBlank())Text(f.hint)},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=if(f.numeric)KeyboardType.Number else KeyboardType.Text),shape=RoundedCornerShape(12.dp))
   }
  }
 }
}

private fun encryptedSurveyPrefs(context:Context):android.content.SharedPreferences {
 val master=MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
 return EncryptedSharedPreferences.create(context,"survey_profile_secure",master,EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
}
