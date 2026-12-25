package com.parth.neoclaw.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import androidx.compose.ui.viewinterop.AndroidView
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
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.parth.neoclaw.engine.AgentOrchestrator
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.parth.neoclaw.models.Message
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONTokener
import org.json.JSONObject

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
 var analyzingPage by remember { mutableStateOf(false) }
 var analysisStatus by remember { mutableStateOf("Add your API key, then analyze this page.") }
 val surveyScope = rememberCoroutineScope()
 var browser by remember { mutableStateOf<WebView?>(null) }
 var requestedUrl by remember { mutableStateOf("") }
 var browserReady by remember { mutableStateOf(false) }
 var captchaPaused by remember { mutableStateOf(false) }
 var activity by remember { mutableStateOf(listOf("Ready — add a survey URL to begin.")) }
   var pageNumber by remember { mutableIntStateOf(0) }
  var totalPagesSeen by remember { mutableIntStateOf(0) }
  var visibleFieldCount by remember { mutableIntStateOf(0) }
  var surveyOutcome by remember { mutableStateOf("Pending") }
  var currentPageTitle by remember { mutableStateOf("Not loaded") }
  var currentPageUrl by remember { mutableStateOf("") }
  var currentQuestion by remember { mutableStateOf("Waiting for page") }
  var nextButtonLabel by remember { mutableStateOf("Not found") }
  var pageLoading by remember { mutableStateOf(false) }
  var autoAdvance by remember { mutableStateOf(true) }
  var lastSiteMessage by remember { mutableStateOf("No result message detected") }
  var lastFingerprint by remember { mutableStateOf("") }
  var lastAutoAdvanceFingerprint by remember { mutableStateOf("") }
  var sessionStartedAt by remember { mutableLongStateOf(0L) }
  var elapsedSeconds by remember { mutableLongStateOf(0L) }
  var loadRequest by remember { mutableIntStateOf(0) }
  var appliedLoadRequest by remember { mutableIntStateOf(-1) }
  fun logEvent(message: String) {
   val stamp=SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
   activity=(activity + "$stamp  $message").takeLast(80)
  }
  fun scanSurveyPage(view: WebView) {
   if (captchaPaused || pageLoading || view.url.isNullOrBlank()) return
   val scanJs = """
    (function(){
     var norm=function(e){return ((e.innerText||e.value||e.getAttribute('aria-label')||e.getAttribute('title')||'')+'').replace(/\s+/g,' ').trim().toLowerCase()};
     var visible=function(e){return !!(e&&e.offsetParent!==null&&!e.disabled&&e.getAttribute('aria-disabled')!=='true')};
     var controls=Array.from(document.querySelectorAll('button,a[href],[role=button],input[type=button],input[type=submit]')).filter(visible);
     var allowed=['next','next page','continue','continue to next','continue to next page','next step','continue survey'];
     var next=controls.find(function(e){
      if(!allowed.includes(norm(e)))return false;
      if(e.tagName==='A'&&e.href){try{if(new URL(e.href,location.href).origin!==location.origin)return false}catch(err){return false}}
      return true;
     });
     var bodyText=((document.body&&document.body.innerText)||'').replace(/\s+/g,' ').trim();
     var fields=Array.from(document.querySelectorAll('input:not([type=hidden]),textarea,select'));
     var first=fields.find(function(e){
      var type=(e.type||'').toLowerCase();
      if(['checkbox','radio','file','submit','button'].includes(type))return false;
      return !((e.value||'').trim());
     });
     var question='';
     if(first){var labels=first.labels;question=(first.getAttribute('aria-label')||(labels&&labels.length?labels[0].innerText:'')||first.getAttribute('placeholder')||first.name||first.id||'Unanswered field').trim()}
     var headings=Array.from(document.querySelectorAll('h1,h2,h3,legend')).filter(visible).map(norm).slice(0,8).join('|');
     var controlLabels=controls.map(norm).slice(0,12).join('|');
     var fieldLabels=fields.map(function(e){return e.getAttribute('aria-label')||e.getAttribute('name')||e.getAttribute('id')||e.tagName}).slice(0,16).join('|');
     var progress=document.querySelector('[aria-valuenow]')?document.querySelector('[aria-valuenow]').getAttribute('aria-valuenow'):'';
     var fingerprint=[location.href,document.title,headings,fieldLabels,controlLabels,progress,bodyText.slice(0,220),bodyText.slice(-180)].join('¦');
     var captchaText=/verify (that )?you are human|prove (that )?you are human|security challenge|human verification|complete the captcha|enter the characters|captcha required/i.test(bodyText) ||
       (/captcha/i.test(bodyText)&&/enter|solve|complete|verify|challenge/i.test(bodyText));
     var captchaFrame=!!document.querySelector('iframe[src*="captcha" i],iframe[title*="captcha" i],[id*="captcha" i],[class*="captcha" i]');
     var captchaResponse=document.querySelector('textarea[name="g-recaptcha-response"],input[name="g-recaptcha-response"],textarea[name="h-captcha-response"],input[name="h-captcha-response"]');
     var captcha=captchaText || (captchaFrame && !(captchaResponse && (captchaResponse.value||'').trim()));
     var done=/thank you for completing|survey completed|successfully submitted|your response has been recorded/i.test(bodyText);
     var rejected=/screened out|not eligible|you do not qualify|disqualified|not a match for this survey/i.test(bodyText);
     var message=done?'Website completion message detected':(rejected?'Website ineligibility message detected':'No clear result message');
     return JSON.stringify({captcha:captcha,done:done,rejected:rejected,hasNext:!!next,nextLabel:next?norm(next):'',
      fieldCount:fields.length,question:question||(fields.length?'Form fields found in page DOM':'No form fields detected'),
      title:document.title||'Untitled page',url:location.href,fingerprint:fingerprint,message:message});
    })()
   """.trimIndent()
   view.evaluateJavascript(scanJs) { raw ->
    val decoded=try { JSONTokener(raw ?: "null").nextValue() as? String } catch (_:Exception) { null }
    if(decoded.isNullOrBlank()) return@evaluateJavascript
    val data=try { JSONObject(decoded) } catch (_:Exception) { return@evaluateJavascript }
    if(data.optBoolean("captcha")) {
     if(!captchaPaused){captchaPaused=true;logEvent("CAPTCHA detected — paused for manual completion")}
     return@evaluateJavascript
    }
    val fingerprint=data.optString("fingerprint")
    if(fingerprint.isNotBlank()&&fingerprint!=lastFingerprint){
     lastFingerprint=fingerprint
     pageNumber+=1
     totalPagesSeen=pageNumber
     currentPageTitle=data.optString("title","Untitled page")
     currentPageUrl=data.optString("url",view.url ?: "")
     logEvent("Page $pageNumber detected: $currentPageTitle")
    }
    visibleFieldCount=data.optInt("fieldCount",0)
    currentQuestion=data.optString("question","Page scanned")
    val hasNext=data.optBoolean("hasNext")
    nextButtonLabel=if(hasNext)data.optString("nextLabel","Next / Continue") else "Not found"
    if(data.optBoolean("done") && surveyOutcome != "Site reported completion"){
     surveyOutcome="Site reported completion"
     lastSiteMessage=data.optString("message","Website completion message detected")
     logEvent(lastSiteMessage)
    }else if(data.optBoolean("rejected") && surveyOutcome != "Site reported screening out"){
     surveyOutcome="Site reported screening out"
     lastSiteMessage=data.optString("message","Website ineligibility message detected")
     logEvent(lastSiteMessage)
    }
    if(hasNext && autoAdvance && surveyOutcome == "Pending" && fingerprint != lastAutoAdvanceFingerprint){
     lastAutoAdvanceFingerprint=fingerprint
     logEvent("Eligible Next / Continue control detected")
     val clickJs="""
      (function(){
       var norm=function(e){return ((e.innerText||e.value||e.getAttribute('aria-label')||e.getAttribute('title')||'')+'').replace(/\s+/g,' ').trim().toLowerCase()};
       var visible=function(e){return !!(e&&e.offsetParent!==null&&!e.disabled&&e.getAttribute('aria-disabled')!=='true')};
       var allowed=['next','next page','continue','continue to next','continue to next page','next step','continue survey'];
       var controls=Array.from(document.querySelectorAll('button,a[href],[role=button],input[type=button],input[type=submit]')).filter(visible);
       var next=controls.find(function(e){if(!allowed.includes(norm(e)))return false;if(e.tagName==='A'&&e.href){try{if(new URL(e.href,location.href).origin!==location.origin)return false}catch(err){return false}}return true});
       if(next){next.click();return 'clicked'}return 'not-found';
      })()
     """.trimIndent()
     view.evaluateJavascript(clickJs){clickRaw->
      val clicked=try{JSONTokener(clickRaw ?: "null").nextValue() as? String}catch(_:Exception){null}
      if(clicked=="clicked")logEvent("Advanced using Next / Continue in the same browser session")
      else{lastAutoAdvanceFingerprint="";logEvent("Next / Continue changed before activation; waiting")}
     }
    }
   }
  }

  fun analyzeAndFillPage(view: WebView) {
   if (analyzingPage || captchaPaused || pageLoading) return
   if (!orchestrator.llmService.hasAPIKey) { analysisStatus="Add an API key first."; return }
   analyzingPage=true
   analysisStatus="Reading page and matching confirmed profile details…"
   val js = """
    (function(){var els=Array.from(document.querySelectorAll('input:not([type=hidden]),textarea,select'));var text=((document.body&&document.body.textContent)||'').replace(/\\s+/g,' ').trim();return JSON.stringify({title:document.title,url:location.href,text:text.slice(0,16000),fields:els.map(function(e,i){var labels=e.labels?Array.from(e.labels).map(function(l){return l.innerText}).join(' '):'';return {id:e.id||'',name:e.name||'',type:(e.type||e.tagName||'').toLowerCase(),label:(e.getAttribute('aria-label')||labels||e.getAttribute('placeholder')||e.name||e.id||('Field '+(i+1))).trim(),value:e.value||'',visible:!!(e.offsetWidth||e.offsetHeight||e.getClientRects().length),options:e.tagName==='SELECT'?Array.from(e.options).map(function(o){return {text:o.text,value:o.value}}).slice(0,25):[]}})})})()
   """.trimIndent()
   view.evaluateJavascript(js) { raw ->
    val encoded=try { JSONTokener(raw ?: "null").nextValue() as? String } catch (_:Exception) { null }
    val page=try { encoded?.let { JSONObject(it) } } catch (_:Exception) { null }
    if(page==null){analyzingPage=false;analysisStatus="Could not read the page.";return@evaluateJavascript}
    val profile=JSONObject()
    fields.forEach { field -> values[field.key].orEmpty().trim().takeIf { it.isNotBlank() }?.let { profile.put(field.key,it) } }
    if(profile.length()==0){analyzingPage=false;analysisStatus="Complete your profile first. Unknown answers remain blank.";return@evaluateJavascript}
    val prompt = """
You are a conservative survey form mapper. Return ONLY JSON: {"answers":[{"field":"exact DOM id or name","value":"exact copied profile value"}]}.
PAGE_DATA: ${page}
USER_PROFILE: ${profile}
Only copy a value verbatim from USER_PROFILE. Never infer, estimate, calculate, or invent. Omit unknown or ambiguous answers. Only map ordinary text, number, and select fields. Do not answer consent, legal, sensitive, CAPTCHA, security, or eligibility questions. Never submit the form or navigate.
    """.trimIndent()
    surveyScope.launch {
     try {
      val response=orchestrator.llmService.send(
       messages=listOf(Message(role=Message.Role.user,content=prompt)),
       systemPrompt="Return strict JSON only. Copy only exact values from the provided profile; omit anything uncertain.",
       tools=emptyList(),onToken={},onToolCalls={}
      )
      val jsonText=response.content.substringAfter("{","").let { if(it.isNotBlank()) "{$it" else "" }
      val answers=JSONObject(jsonText).optJSONArray("answers") ?: org.json.JSONArray()
      val allowedValues=fields.mapNotNull { values[it.key].orEmpty().trim().takeIf { v -> v.isNotBlank() } }.toSet()
      val safe=org.json.JSONArray()
      for(i in 0 until answers.length()){
       val a=answers.optJSONObject(i) ?: continue
       val target=a.optString("field").trim()
       val value=a.optString("value").trim()
       if(target.isNotBlank() && value in allowedValues) safe.put(JSONObject().put("field",target).put("value",value))
      }
      val payloadJs=JSONObject.quote(JSONObject().put("answers",safe).toString())
      val fillJs="""
       (function(){var d=JSON.parse($payloadJs);var count=0;d.answers.forEach(function(a){var e=null;try{e=document.getElementById(a.field)||document.querySelector('[name="'+CSS.escape(a.field)+'"]')}catch(x){}if(!e||!e.offsetParent)return;var t=(e.type||'').toLowerCase();if(['checkbox','radio','file','submit','button','password','hidden'].includes(t))return;if(e.tagName==='SELECT'){var o=Array.from(e.options).find(function(x){return x.value===a.value||x.text.trim()===a.value});if(!o)return;e.value=o.value}else{e.value=a.value}e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));count++});return String(count)})()
      """.trimIndent()
      view.evaluateJavascript(fillJs){ countRaw ->
       val count=try{JSONTokener(countRaw ?: "0").nextValue() as? String ?: "0"}catch(_:Exception){"0"}
       analysisStatus="Analysis complete — $count confirmed field(s) filled. Review them before continuing."
       logEvent("AI analysis completed; $count profile-matched field(s) filled")
       analyzingPage=false
      }
     } catch(e:Exception) {
      analysisStatus="Analysis failed: ${e.message ?: "Check API key and model settings"}"
      logEvent("AI page analysis failed")
      analyzingPage=false
     }
    }
   }
  }
  DisposableEffect(browserReady,browser) {
   val activeBrowser=browser
   if(!browserReady||activeBrowser==null){
    onDispose { }
   }else{
    val handler=Handler(Looper.getMainLooper())
    val poller=object:Runnable{
     override fun run(){
      if(!captchaPaused&&!pageLoading)scanSurveyPage(activeBrowser)
      if(sessionStartedAt>0L)elapsedSeconds=((System.currentTimeMillis()-sessionStartedAt)/1000L).coerceAtLeast(0L)
      handler.postDelayed(this,1500L)
     }
    }
    handler.post(poller)
    onDispose{handler.removeCallbacks(poller)}
   }
  }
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
       totalPagesSeen=0
       visibleFieldCount=0
       elapsedSeconds=0L
       sessionStartedAt=System.currentTimeMillis()
       lastFingerprint=""
       lastAutoAdvanceFingerprint=""
       nextButtonLabel="Checking page"
       currentPageTitle="Loading"
       currentPageUrl=url
       currentQuestion="Waiting for page scan"
       lastSiteMessage="No result message detected"
       logEvent("Survey opened — تم فتح رابط الاستبيان")
       loadRequest+=1
       browserReady=true
       captchaPaused=false
       pageLoading=true
       surveyOutcome="Pending"
       logEvent("Opening survey in the existing browser view")
      }else logEvent("Please enter a valid HTTPS survey URL")},modifier=Modifier.weight(1f)) { Icon(Icons.Default.PlayArrow,null); Spacer(Modifier.width(6.dp)); Text("Open Survey") }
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
          currentPageUrl=url
          scanSurveyPage(view)
         }
        }
        browser=this
       }
      },modifier=Modifier.fillMaxWidth().height(440.dp),update={ view ->
       if(browser!==view) browser=view
       if(requestedUrl.isNotBlank() && appliedLoadRequest != loadRequest) {
         appliedLoadRequest=loadRequest
         view.loadUrl(requestedUrl)
        }
      })
      if(captchaPaused) {
        Text("CAPTCHA needs your attention. Solve it in this browser window, then resume.",color=cs.error,fontWeight=FontWeight.Medium)
        Button(onClick={
         captchaPaused=false
         lastAutoAdvanceFingerprint=""
         logEvent("User resumed after CAPTCHA in the same browser session")
         browser?.let { scanSurveyPage(it) }
        },modifier=Modifier.fillMaxWidth()) { Icon(Icons.Default.PlayArrow,null); Spacer(Modifier.width(6.dp)); Text("Resume") }
       }
       Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=cs.surfaceVariant)) {
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
         Text("Live Agent Dashboard",fontWeight=FontWeight.Bold,fontSize=18.sp)
         Row(verticalAlignment=Alignment.CenterVertically) {
          Text(if(captchaPaused) "Paused — CAPTCHA" else if(pageLoading) "Loading page" else "Monitoring",fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
          Text("Page $pageNumber",color=cs.primary,fontWeight=FontWeight.Bold)
         }
         if(pageLoading) LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
         Text("Session elapsed: " + (elapsedSeconds / 60) + "m " + (elapsedSeconds % 60) + "s",fontSize=13.sp)
         Text("Pages detected: $totalPagesSeen  •  Visible fields: $visibleFieldCount",fontSize=13.sp)
         Text("Current page: $currentPageTitle",fontSize=13.sp)
         Text("Page host: " + (android.net.Uri.parse(currentPageUrl).host ?: "Unavailable"),fontSize=12.sp,color=cs.onSurfaceVariant)
         Text("Current question: $currentQuestion",fontSize=13.sp)
         Text("Navigation control: $nextButtonLabel",fontSize=13.sp)
         Text("Website result: $surveyOutcome",fontSize=13.sp,fontWeight=FontWeight.SemiBold)
         Text("Site signal: $lastSiteMessage",fontSize=12.sp,color=cs.onSurfaceVariant)
         Row(verticalAlignment=Alignment.CenterVertically) {
          Text("Auto-follow Next / Continue",modifier=Modifier.weight(1f),fontSize=13.sp)
          Switch(checked=autoAdvance,onCheckedChange={autoAdvance=it;lastAutoAdvanceFingerprint="";logEvent(if(it) "Auto-follow enabled" else "Auto-follow disabled")})
         }
         OutlinedButton(onClick = { val currentBrowser = browser; if (currentBrowser != null) scanSurveyPage(currentBrowser) }, modifier=Modifier.fillMaxWidth(), enabled=!pageLoading&&!captchaPaused) { Text("Scan current page") }
         Button(onClick={browser?.let { analyzeAndFillPage(it) }},modifier=Modifier.fillMaxWidth(),enabled=!pageLoading&&!captchaPaused&&!analyzingPage&&apiKeyAdded){Text(if(analyzingPage) "Analyzing…" else "Analyze & Fill Confirmed Fields")}
         Text(analysisStatus,fontSize=12.sp,color=cs.onSurfaceVariant)
         Text("Only clear Next / Continue controls are followed. Submit, Finish, Complete and unclear actions are not activated.",fontSize=11.sp,color=cs.onSurfaceVariant)
        }
       }
       Text("Survey Activity",fontWeight=FontWeight.Bold,fontSize=18.sp)
      ActivityLine("Survey opened","تم فتح رابط الاستبيان","Opened")
      ActivityLine("Pages detected","$totalPagesSeen pages observed in this browser session","Live")
       ActivityLine("Visible fields","$visibleFieldCount fields detected on the current page","Live")
      ActivityLine("Current page",currentPageTitle+" — "+(android.net.Uri.parse(currentPageUrl).host ?: "Unavailable"),if(pageLoading) "Loading" else "Loaded")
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
