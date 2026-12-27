package cc.ysmao.appletv
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import coil.compose.AsyncImage
import android.content.Intent
import android.net.Uri
internal fun feedPositions(count:Int,cfg:HomePluginConfig?,start:Int):List<Int> {
 if(cfg==null||cfg.feedMax<=0)return emptyList()
 return generateSequence(start.coerceAtLeast(1)){it+cfg.feedInterval.coerceAtLeast(1)}.take(cfg.feedMax).takeWhile{it<count}.toList()
}
@Composable internal fun rememberFeedStart(cfg:HomePluginConfig?,key:Any):Int=remember(key,cfg?.feedMode,cfg?.feedStart){
 val base=(cfg?.feedStart?:8).coerceAtLeast(1)
 if(cfg?.feedMode=="fixed")base else (base-2).coerceAtLeast(1)+kotlin.random.Random.nextInt(5)
}
@Composable internal fun feedVisible(cfg:HomePluginConfig?):Boolean{
 val ctx=LocalContext.current
 val prefs=remember(ctx){ctx.getSharedPreferences("cms_session",android.content.Context.MODE_PRIVATE)}
 val user=prefs.getString("username","").orEmpty()
 var vip by remember(user,cfg){mutableStateOf(false)}
 var memberChecked by remember(user,cfg){mutableStateOf(false)}
 LaunchedEffect(user,cfg){
   memberChecked=false
   vip=if(user.isBlank()||cfg==null)false else cfg.isAdExempt(StartupDataCache.loadMemberInfo(ctx,user))
   memberChecked=true
 }
 return cfg!=null&&cfg.homeFeedEnabled==1&&cfg.homeFeedImage.isNotBlank()&&(cfg.homeFeedExpiresAt<=0L||System.currentTimeMillis()/1000L<cfg.homeFeedExpiresAt)&&
   (!cfg.hasAdExemptions()||memberChecked)&&!(cfg.hasAdExemptions()&&vip)
}
@Composable internal fun FeedPoster(cfg:HomePluginConfig,height:Int,statSlot:String="home_feed"){
 val ctx=LocalContext.current
 val scope=rememberCoroutineScope()
 var impressionTracked by remember(cfg.homeFeedImage,statSlot){mutableStateOf(false)}
 Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(8.dp))
   .clickable(enabled=cfg.homeFeedLink.isNotBlank()){
     trackAdEvent(scope,ctx,"ad_click",statSlot)
     runCatching{ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(cfg.homeFeedLink)))}
   }){
   AsyncImage(model=posterUrl(cfg.homeFeedImage),contentDescription=null,
     modifier=Modifier.fillMaxSize(),
     contentScale=androidx.compose.ui.layout.ContentScale.Crop,
     onSuccess={if(!impressionTracked){impressionTracked=true;trackAdEvent(scope,ctx,"ad_impression",statSlot)}})
 }
}