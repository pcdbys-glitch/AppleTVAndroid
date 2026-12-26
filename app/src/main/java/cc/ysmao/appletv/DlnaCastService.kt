package cc.ysmao.appletv
import android.app.*
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect

data class CastSession(val device:DlnaDevice,val episodes:List<Pair<String,String>>,val index:Int,val autoNext:Boolean,val ready:String="",val message:String="")
object CastSessionController {
 val state=MutableStateFlow<CastSession?>(null)
 fun stop(){state.value=null}
}
class DlnaCastService:Service(){
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private var worker:Job?=null
 override fun onCreate(){super.onCreate()
  getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("cast","投屏播放",NotificationManager.IMPORTANCE_LOW))
  startForeground(2408,notification("正在准备投屏"))
  scope.launch { CastSessionController.state.collect { s ->
   worker?.cancel()
   if(s==null){stopSelf()} else {worker=scope.launch {monitor(s)}}
  }}
 }
 private fun notification(msg:String)=NotificationCompat.Builder(this,"cast").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("影视猫 · 投屏中").setContentText(msg).setOngoing(true).setContentIntent(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)).addAction(android.R.drawable.ic_media_pause,"结束投屏",PendingIntent.getService(this,1,Intent(this,DlnaCastService::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE)).build()
 private suspend fun monitor(s:CastSession){
  if(s.message.startsWith("投屏失败"))return
  val ep=s.episodes.getOrNull(s.index)?:return
  if(s.ready!=ep.second){
   val result=runCatching{DlnaRenderer.play(s.device,ep.second,ep.first)}
   currentCoroutineContext().ensureActive()
   if(CastSessionController.state.value!=s)return
   if(result.isFailure){CastSessionController.state.value=s.copy(message="投屏失败："+result.exceptionOrNull()?.message);return}
   CastSessionController.state.value=s.copy(ready=ep.second,message="正在投屏："+ep.first);return
  }
  var observed=false;var pos=0L;var duration=0L;var polls=0;var done=false
  while(currentCoroutineContext().isActive){
   getSystemService(NotificationManager::class.java).notify(2408,notification(s.message))
   val status=runCatching{DlnaRenderer.playbackStatus(s.device)}.getOrNull()
   currentCoroutineContext().ensureActive()
   if(CastSessionController.state.value!=s)return
   if(status!=null){
    if(status.positionMs>0)pos=status.positionMs
    if(status.durationMs>0)duration=status.durationMs
    if(status.state=="PLAYING")observed=true
    if(!done&&polls>=2&&observed&&status.state in setOf("STOPPED","NO_MEDIA_PRESENT")&&duration>0&&pos>=(duration-8000).coerceAtLeast(0)){
     done=true
     if(s.autoNext&&s.index<s.episodes.lastIndex)CastSessionController.state.value=s.copy(index=s.index+1,ready="",message="正在投屏下一集")
     else CastSessionController.state.value=s.copy(message=if(s.index==s.episodes.lastIndex)"已播放至最后一集" else "本集播放完成，自动连播已关闭")
     return
    }
   }
   polls++;delay(2500)
  }
 }
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
  if(intent?.action=="stop"){
   val device=CastSessionController.state.value?.device
   CastSessionController.stop()
   if(device!=null)CoroutineScope(Dispatchers.IO).launch{runCatching{DlnaRenderer.stop(device)}}
  }
  return START_NOT_STICKY
 }
 override fun onDestroy(){worker?.cancel();scope.cancel();super.onDestroy()}
 override fun onBind(intent:Intent?):IBinder?=null
}