package cn.shiying.save;
import android.app.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

public class Main extends Activity {
 EditText input;
 TextView status;
 Button save,stop;
 volatile boolean cancelled;
 boolean timedOut;
 static long mediaBytes(File dir){
  long total=0;File[] files=dir.listFiles();
  if(files!=null)for(File f:files)if(f.isFile()&&!f.getName().startsWith("caption."))total+=f.length();
  return total;
 }
 void monitor(java.lang.Process proc,File tmp){
  new Thread(()->{
   long bytes=0,last=SystemClock.elapsedRealtime();
   while(proc.isAlive()&&!cancelled){
    SystemClock.sleep(1000);
    long next=mediaBytes(tmp),now=SystemClock.elapsedRealtime();
    if(next!=bytes){last=now;bytes=next;}
    if(now-last>=45000){
     runOnUiThread(()->{if(active==proc&&proc.isAlive()&&!cancelled){timedOut=true;stopPreview();}});
     break;
    }
   }
  }).start();
 }
 volatile java.lang.Process active;
 void stopPreview(){
  if(cancelled)return;
  cancelled=true;stop.setEnabled(false);status.setText("正在停止…");
  java.net.HttpURLConnection connection=transfer;
  if(connection!=null)new Thread(connection::disconnect).start();
  java.lang.Process proc=active;
  if(proc!=null)new Thread(()->{
   try{proc.getOutputStream().close();}catch(IOException ignored){}
   try{if(!proc.waitFor(1200,java.util.concurrent.TimeUnit.MILLISECONDS))proc.destroyForcibly();}
   catch(InterruptedException e){Thread.currentThread().interrupt();}
  }).start();
 }
 void endPreview(boolean ready){
  active=null;stop.setVisibility(View.GONE);save.setVisibility(View.VISIBLE);save.setEnabled(ready);
  if(cancelled)status.setText(timedOut?"45 秒未收到新媒体数据，已停止。请重试或换个链接。":"已停止解析");
 }
 long started;
 volatile long readyMs,headersMs;
 volatile boolean reused;
 TextView performance;
 volatile java.net.HttpURLConnection transfer;
 void timing(String step){
  long ms=SystemClock.elapsedRealtime()-started;
  if(step.equals("cache-hit"))reused=true;
  if(step.equals("direct-headers"))headersMs=ms;
  if(step.equals("media-ready"))readyMs=ms;
  if(step.equals("initial-seek")&&performance!=null){
   String source=reused?"缓存":headersMs>0?"连接 "+headersMs+" ms · ":"";
   performance.setText(source+"媒体就绪 "+readyMs+" ms · 首次定位 "+ms+" ms");
  }
 }
 File replayDir(){return new File(getCacheDir(),"video-replay");}
 boolean videoMode(String type){return type.equals("auto")||type.equals("video");}
 boolean replay(File tmp,String url,String type){
  if(!videoMode(type))return false;
  File dir=replayDir(),index=new File(dir,"index");
  if(!index.isFile())return false;
  try{
   long age=System.currentTimeMillis()-index.lastModified();
   if(age<0||age>30*60*1000L){clearTemp(dir);return false;}
   try(DataInputStream in=new DataInputStream(new FileInputStream(index))){
    if(!url.equals(in.readUTF())||!type.equals(in.readUTF()))return false;
    String name=in.readUTF();
    if(!name.equals(new File(name).getName()))return false;
    File src=new File(dir,name);
    if(!src.isFile()||src.length()!=in.readLong())return false;
    String caption=in.readUTF();
    if(!caption.isEmpty())java.nio.file.Files.write(new File(tmp,"caption.txt").toPath(),caption.getBytes("UTF-8"));
    java.nio.file.Files.createLink(new File(tmp,name).toPath(),src.toPath());
    return true;
   }
  }catch(IOException|RuntimeException e){clearTemp(dir);return false;}
 }
 void retain(File f,String url,String type,String caption){
  if(!videoMode(type)||!isVideo(f)||f.length()>128L*1024*1024)return;
  File dir=replayDir();clearTemp(dir);dir.mkdirs();
  try{
   java.nio.file.Files.createLink(new File(dir,f.getName()).toPath(),f.toPath());
   try(DataOutputStream out=new DataOutputStream(new FileOutputStream(new File(dir,"index")))){
    out.writeUTF(url);out.writeUTF(type);out.writeUTF(f.getName());out.writeLong(f.length());out.writeUTF(caption);
   }
  }catch(IOException|RuntimeException e){clearTemp(dir);}
 }
 boolean directMp4(File tmp,String url,String type){
  if(!videoMode(type)||!url.startsWith("https://")||url.indexOf(' ')>=0)return false;
  File part=new File(tmp,"direct.part");
  try{
   java.net.URI uri=new java.net.URI(url);
   if(uri.getHost()==null||uri.getUserInfo()!=null||uri.getPort()!=-1&&uri.getPort()!=443||
      !uri.getPath().toLowerCase(Locale.ROOT).endsWith(".mp4"))return false;
   for(java.net.InetAddress addr:java.net.InetAddress.getAllByName(uri.getHost())){
    if(addr.isAnyLocalAddress()||addr.isLoopbackAddress()||addr.isSiteLocalAddress()||addr.isLinkLocalAddress()||addr.isMulticastAddress())return false;
    byte[] ip=addr.getAddress();
    if(ip.length==16&&(ip[0]&0xe0)!=0x20)return false;
    if(ip.length==4){
     int a=ip[0]&255,b=ip[1]&255;
     if(a==0||a>=224||a==100&&b>=64&&b<=127||a==192&&b==0||a==198&&(b==18||b==19||b==51)||a==203&&b==0)return false;
    }
   }
   if(cancelled)return false;
   java.net.HttpURLConnection conn=(java.net.HttpURLConnection)uri.toURL().openConnection();
   transfer=conn;conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(4500);conn.setReadTimeout(12000);
   if(conn.getResponseCode()!=200||!"video/mp4".equalsIgnoreCase(conn.getContentType().split(";")[0]))return false;
   timing("direct-headers");
   runOnUiThread(()->{if(!cancelled)status.setText("正在下载视频…");});
   long size=conn.getContentLengthLong();
   try(InputStream in=conn.getInputStream();OutputStream out=new FileOutputStream(part)){
    byte[] buf=new byte[65536];int n;
    while(!cancelled&&(n=in.read(buf))!=-1)out.write(buf,0,n);
   }
   if(cancelled||part.length()<12||size>=0&&size!=part.length())return false;
   try(DataInputStream in=new DataInputStream(new FileInputStream(part))){
    in.readInt();if(in.readInt()!=0x66747970)return false;
   }
   return part.renameTo(new File(tmp,"拾影.mp4"));
  }catch(Exception e){return false;}
  finally{java.net.HttpURLConnection c=transfer;transfer=null;if(c!=null)c.disconnect();part.delete();}
 }
 Spinner mode;
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 LinearLayout box;
 static final int ink=0xff192f6b, teal=0xff344ca5;
 GradientDrawable panel(int color,int radius){
  GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(radius));
  bg.setStroke(Math.max(1,dp(1)),0xcaffffff);return bg;
 }
 void style(Button b,boolean primary){
  GradientDrawable bg=panel(0xafffffff,18);
  if(primary){
   bg.setColors(new int[]{0xff0875be,0xff3459db,0xff694ed1});
   bg.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);bg.setStroke(0,0);
   bg.setCornerRadius(dp(21));
  }
  b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x333978ff),bg,null));
  b.setStateListAnimator(null);b.setElevation(primary?dp(3):0);
  b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{primary?0xbbffffff:0x77405768,primary?-1:teal}));
  b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(8),0,dp(8),0);
  b.setAllCaps(false);b.setTextSize(primary?17:14);
 }
 Button action(LinearLayout row,String title){
  Button b=new Button(this);b.setText(title);style(b,false);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);
  p.setMargins(dp(3),0,dp(3),0);row.addView(b,p);return b;
 }
 TextView text(String s,int size,int color){
  TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;
 }
 void add(LinearLayout parent,View v,int height,int gap){
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,height);lp.topMargin=dp(gap);parent.addView(v,lp);
 }
 void glass(AlertDialog d){
  Window win=d.getWindow();win.setBackgroundDrawable(panel(0xf5edf3ff,28));win.setDimAmount(.25f);
  if(Build.VERSION.SDK_INT>=31)win.setBackgroundBlurRadius(dp(24));
  for(int i=-1;i>=-3;i--)if(d.getButton(i)!=null)d.getButton(i).setTextColor(teal);
 }
 LinearLayout dialogHeading(String title){
  LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(18),dp(17),dp(18),dp(6));
  row.addView(new Mark(),dp(42),dp(42));
  TextView t=text(title,19,ink);t.setTypeface(null,1);t.setPadding(dp(10),0,0,0);row.addView(t,new LinearLayout.LayoutParams(0,-2,1));
  row.addView(text("✦",22,0xff8764df));return row;
 }
 void tint(SeekBar bar){
  bar.setProgressTintList(ColorStateList.valueOf(0xff64dfff));bar.setThumbTintList(ColorStateList.valueOf(0xffa5edff));
 }
 class Stars extends Drawable{
  Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
  public void draw(Canvas c){
   Rect r=getBounds();pen.setTextAlign(Paint.Align.CENTER);
   for(int i=0;i<18;i++){
    pen.setTextSize(dp(7+i%4*3));pen.setColor(i%3==0?0x99ffffff:0x8871efff);
    c.drawText("✦",r.left+(i*37%101)*r.width()/101f,r.top+(i*29%89+10)*r.height()/100f,pen);
   }
  }
  public int getOpacity(){return PixelFormat.TRANSLUCENT;}
  public void setColorFilter(ColorFilter f){pen.setColorFilter(f);}
  public void setAlpha(int a){pen.setAlpha(a);}
 }
 class Sky extends View{
  Sky(){super(Main.this);}
  void glow(Canvas c,float x,float y,float r,int color){
   Paint p=new Paint(Paint.DITHER_FLAG);
   p.setShader(new RadialGradient(x,y,r,color,color&0xffffff,Shader.TileMode.CLAMP));c.drawPaint(p);
  }
  protected void onDraw(Canvas c){
   float w=getWidth(),h=getHeight();
   c.drawColor(0xffeef6ff);
   glow(c,.05f*w,.25f*h,.94f*w,0xff81cbff);
   glow(c,.98f*w,.37f*h,.96f*w,0xffbeaaff);
   glow(c,.84f*w,.9f*h,.92f*w,0xff8ce7ff);
   glow(c,.04f*w,.92f*h,.66f*w,0xffd7c9ff);
   Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
   for(int i=0;i<3;i++){
    Path path=new Path();float dy=i*w*.06f;
    path.moveTo(0,h*.8f+dy);path.cubicTo(w*.44f,h*.53f+dy,w*.66f,h*.86f+dy,w,h*.58f+dy);
    path.lineTo(w,h);path.lineTo(0,h);path.close();
    p.setColor(0x22ffffff);c.drawPath(path,p);
   }
   Stars stars=new Stars();stars.setBounds(0,(int)(h*.58),getWidth(),getHeight());stars.draw(c);
  }
 }
 class Mark extends ImageView{
  Mark(){
   super(Main.this);
   setImageResource(getApplicationInfo().icon);
   setScaleType(ScaleType.CENTER_CROP);
   setBackground(panel(-1,16));
   setClipToOutline(true);
  }
 }
 String platform(String url){
  String h=Uri.parse(url.split(" ",2)[0]).getHost();
  if(h==null)return "作品";
  String[] domains={"xhslink.com","xiaohongshu.com","xhscdn.com","xhslink.cn","douyin.com","kuaishou.com","bilibili.com","b23.tv","youtube.com","youtu.be","facebook.com","x.com","twitter.com","instagram.com","tiktok.com","weibo.com"};
  String[] names={"小红书","小红书","小红书","小红书","抖音","快手","哔哩哔哩","哔哩哔哩","YouTube","YouTube","Facebook","X","X","Instagram","TikTok","微博"};
  for(int i=0;i<domains.length;i++)if(h.equals(domains[i])||h.endsWith("."+domains[i]))return names[i];
  return "作品";
 }
 void forget(SharedPreferences.Editor edit,String url){
  for(String k:new String[]{"name:","kind:","cover:","mode:"})edit.remove(k+url);
 }
 void remember(String url,List<File> media,String caption,String type){
  SharedPreferences prefs=getPreferences(0);
  ArrayList<String> lines=new ArrayList<>(Arrays.asList(prefs.getString("recent","").split("\n")));
  lines.remove("");lines.remove(url);lines.add(0,url);
  SharedPreferences.Editor edit=prefs.edit();
  while(lines.size()>15)forget(edit,lines.remove(lines.size()-1));
  File first=media.get(0);
  String kind=media.size()>1?"图集 · "+media.size()+" 项":isVideo(first)?"视频":"图片";
  if("cover".equals(type))kind="封面";
  String title=caption.trim().split("\n",2)[0];
  if(title.startsWith("成功获取")||title.matches("(?i).*(https?://|www\\.|[a-z0-9-]+\\.[a-z]{2,}/).*"))title="";
  if(title.isEmpty()){
   String path=Uri.parse(url.split(" ",2)[0]).getLastPathSegment();
   if(path!=null&&path.matches("(?i)[\\p{L}0-9 _-]{2,35}\\.(mp4|webm|mov|jpg|png|jpeg|webp|gif)"))title=path.substring(0,path.lastIndexOf('.'));
   else title=platform(url).equals("作品")?"未命名作品":platform(url)+"作品";
  }
  edit.putString("name:"+url,title.substring(0,Math.min(90,title.length()))).putString("kind:"+url,kind).putString("mode:"+url,type)
      .remove("cover:"+url).putString("recent",String.join("\n",lines)).apply();
 }
 void history(){
  if(!save.isEnabled()){Toast.makeText(this,"请先停止解析或等待当前任务结束",Toast.LENGTH_SHORT).show();return;}
  SharedPreferences prefs=getPreferences(0);
  String s=prefs.getString("recent","");
  if(s.isEmpty()){status.setText("还没有预览过的作品");return;}
  String[] links=s.split("\n");
  ScrollView scroll=new ScrollView(this);
  LinearLayout list=new LinearLayout(this);list.setOrientation(1);list.setPadding(dp(14),dp(6),dp(14),dp(10));scroll.addView(list);
  AlertDialog dialog=new AlertDialog.Builder(this).setCustomTitle(dialogHeading("最近作品")).setView(scroll).setNegativeButton("关闭",null)
   .setNeutralButton("清空记录",(d,i)->glass(new AlertDialog.Builder(this).setTitle("清空作品记录？").setMessage("将移除本机记录和缩略图，相册中的文件会保留。").setNegativeButton("取消",null).setPositiveButton("清空",(a,b)->{
     SharedPreferences.Editor edit=prefs.edit();for(String u:links)forget(edit,u);edit.remove("recent").apply();clearTemp(replayDir());
   }).show())).create();
  int n=0;
  for(String u:links){
   String source=platform(u);
   String title=prefs.getString("name:"+u,(source.equals("作品")?"历史":source)+"作品 "+(++n));
   String detail=prefs.getString("kind:"+u,"点按重新预览");
   LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(10),dp(10),dp(10),dp(10));
   row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x333978ff),panel(0xcaffffff,20),null));add(list,row,-2,8);
   String cover=prefs.getString("cover:"+u,null);
   if(cover!=null){
    byte[] bytes=android.util.Base64.decode(cover,android.util.Base64.NO_WRAP);
    ImageView pic=new ImageView(this);pic.setImageBitmap(BitmapFactory.decodeByteArray(bytes,0,bytes.length));pic.setScaleType(ImageView.ScaleType.CENTER_CROP);pic.setBackground(panel(-1,13));pic.setClipToOutline(true);row.addView(pic,dp(60),dp(60));
   }else row.addView(new Mark(),dp(60),dp(60));
   LinearLayout info=new LinearLayout(this);info.setOrientation(1);info.setPadding(dp(12),0,dp(6),0);
   TextView name=text(title,16,ink);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);info.addView(name);
   add(info,text(detail,13,teal),-2,4);row.addView(info,new LinearLayout.LayoutParams(0,-2,1));row.addView(text("›",24,teal));
   row.setOnClickListener(v->{dialog.dismiss();startPreview(u,prefs.getString("mode:"+u,"auto"));});
  }
  dialog.show();glass(dialog);
 }
 void clearTemp(File dir){
  File[] parts=dir.listFiles();
  if(parts!=null)for(File f:parts){if(f.isDirectory())clearTemp(f);else f.delete();}
  dir.delete();
 }
 VideoView playing;
 @Override protected void onPause(){
  if(playing!=null)playing.pause();
  super.onPause();
 }
 boolean isVideo(File f){return f.getName().matches("(?i).*\\.(mp4|mov|mkv|webm|avi|m4v|ts|flv)");}
 final class Photo extends ImageView {
  final Button toggle;
  final SeekBar slider;
  final TextView title;
  final String index;
  final ScaleGestureDetector pinch;
  final GestureDetector taps;
  float lastX,lastY,focusX,focusY;
  Photo(Button button,SeekBar bar,TextView heading){
   super(Main.this);
   toggle=button;slider=bar;title=heading;index=title.getText().toString();
   setScaleType(ScaleType.FIT_CENTER);
   toggle.setOnClickListener(v->change(getScaleX()>1?1:2.5f,getWidth()/2f,getHeight()/2f,0,0));
   slider.setMax(700);slider.setContentDescription("图片缩放比例");
   slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onProgressChanged(SeekBar s,int value,boolean user){
     if(user)change(1+value/100f,getWidth()/2f,getHeight()/2f,0,0);
    }
    public void onStartTrackingTouch(SeekBar s){}
    public void onStopTrackingTouch(SeekBar s){}
   });
   pinch=new ScaleGestureDetector(Main.this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
    public boolean onScaleBegin(ScaleGestureDetector d){
     focusX=d.getFocusX();focusY=d.getFocusY();return true;
    }
    public boolean onScale(ScaleGestureDetector d){
     float x=d.getFocusX(),y=d.getFocusY();
     change(getScaleX()*d.getScaleFactor(),focusX,focusY,x-focusX,y-focusY);
     focusX=x;focusY=y;return true;
    }
   });
   pinch.setQuickScaleEnabled(false);
   taps=new GestureDetector(Main.this,new GestureDetector.SimpleOnGestureListener(){
    public boolean onDown(MotionEvent e){return true;}
    public boolean onDoubleTap(MotionEvent e){
     change(getScaleX()>1?1:2.5f,e.getX(),e.getY(),0,0);return true;
    }
   });
  }
  void change(float value,float fx,float fy,float dx,float dy){
   if(getDrawable()==null||getWidth()==0||getHeight()==0)return;
   float scale=Math.max(1,Math.min(8,value)),ratio=scale/getScaleX();
   android.graphics.RectF bounds=new android.graphics.RectF(getDrawable().getBounds());
   getImageMatrix().mapRect(bounds);
   float x=offset(getTranslationX(),getWidth(),bounds.width(),scale,ratio,fx,dx);
   float y=offset(getTranslationY(),getHeight(),bounds.height(),scale,ratio,fy,dy);
   setScaleX(scale);setScaleY(scale);setTranslationX(x);setTranslationY(y);
   int percent=Math.round(scale*100);
   if(!slider.isPressed())slider.setProgress(percent-100);
   toggle.setText(scale>1?"还原":"放大");
   title.setText(index+"  ·  "+percent+"%");
  }
  float offset(float old,int viewport,float drawn,float scale,float ratio,float focus,float shift){
   float limit=Math.max(0,(drawn*scale-viewport)/2);
   return Math.max(-limit,Math.min(limit,old*ratio+(focus-viewport/2f)*(1-ratio)+shift));
  }
  boolean touch(View v,MotionEvent e){
   pinch.onTouchEvent(e);taps.onTouchEvent(e);
   if(e.getActionMasked()==MotionEvent.ACTION_CANCEL)return true;
   int i=e.getActionMasked()==MotionEvent.ACTION_POINTER_UP&&e.getActionIndex()==0?1:0;
   float x=e.getX(i),y=e.getY(i);
   if(e.getPointerCount()==1&&e.getActionMasked()==MotionEvent.ACTION_MOVE&&!pinch.isInProgress()&&getScaleX()>1)
    change(getScaleX(),x,y,x-lastX,y-lastY);
   lastX=x;lastY=y;return true;
  }
  protected void onSizeChanged(int w,int h,int oldW,int oldH){
   super.onSizeChanged(w,h,oldW,oldH);
   if(oldW>0&&oldH>0)post(()->change(1,w/2f,h/2f,0,0));
  }
 }
 void viewer(List<File> media,int pos,ArrayList<CheckBox> choices){
  File f=media.get(pos);
  Dialog screen=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
  LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);layout.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff263378,0xff0e1535,0xff20295a}));
  LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);head.setPadding(dp(10),dp(9),dp(12),dp(9));layout.addView(head);head.setBackground(new Stars());
  Button back=new Button(this);style(back,false);back.setText("返回列表");head.addView(back);back.setOnClickListener(v->screen.dismiss());
  TextView title=new TextView(this);title.setGravity(Gravity.CENTER);title.setTextColor(-1);title.setText((pos+1)+" / "+media.size());head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  CheckBox mark=new CheckBox(this);mark.setText("选中");mark.setTextColor(-1);mark.setChecked(choices.get(pos).isChecked());mark.setOnClickListener(v->choices.get(pos).performClick());head.addView(mark);
  if(f.getName().startsWith("分享版")){
   TextView warning=new TextView(this);warning.setText("仅取得分享版，可能带平台水印");warning.setTextColor(0xffffdc93);warning.setGravity(Gravity.CENTER);layout.addView(warning);
  }
  FrameLayout stage=new FrameLayout(this);layout.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout controls=new LinearLayout(this);controls.setPadding(dp(6),dp(6),dp(6),dp(14));layout.addView(controls);controls.setBackground(new Stars());
  if(media.size()>1){
   Button prev=action(controls,"上一项");prev.setEnabled(pos>0);prev.setOnClickListener(v->{screen.dismiss();viewer(media,pos-1,choices);});
  }
  screen.setContentView(layout);screen.show();
  if(isVideo(f)){
   VideoView video=new VideoView(this);playing=video;stage.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
   SeekBar seek=new SeekBar(this);tint(seek);seek.setContentDescription("播放进度");seek.setEnabled(false);layout.addView(seek,layout.indexOfChild(controls),new LinearLayout.LayoutParams(-1,dp(48)));
   seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onProgressChanged(SeekBar b,int n,boolean user){if(user)video.seekTo(n);}
    public void onStartTrackingTouch(SeekBar b){}
    public void onStopTrackingTouch(SeekBar b){}
   });
   Button play=action(controls,"加载中");play.setEnabled(false);
   video.setOnPreparedListener(mp->{
    if(!screen.isShowing())return;
    title.setText((pos+1)+" / "+media.size()+"  ·  "+mp.getDuration()/1000+" 秒");
    seek.setMax(mp.getDuration());seek.setEnabled(true);
    timing("player-ready");
    mp.setOnSeekCompleteListener(player->{timing("initial-seek");player.setOnSeekCompleteListener(null);});
    play.setEnabled(true);play.setText("播放");video.seekTo(1);
    Runnable tick=new Runnable(){public void run(){
     if(playing!=video||!screen.isShowing())return;
     if(!seek.isPressed())seek.setProgress(video.getCurrentPosition());
     String time=(pos+1)+" / "+media.size()+"  ·  "+seek.getProgress()/1000+" / "+seek.getMax()/1000+" 秒";
     if(!time.contentEquals(title.getText()))title.setText(time);
     if(!video.isPlaying()&&play.getText().equals("暂停"))play.setText("播放");
     seek.postDelayed(this,350);
    }};
    seek.post(tick);
   });
   play.setOnClickListener(v->{if(video.isPlaying()){video.pause();play.setText("播放");}else{video.start();play.setText("暂停");}});
   video.setOnCompletionListener(mp->play.setText("重播"));
   video.setOnErrorListener((mp,a,b)->{play.setText("格式不支持");play.setEnabled(false);return true;});
   video.setOnInfoListener((mp,a,b)->{if(a==android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START)play.setText("暂停");return false;});
   video.setOnClickListener(v->play.performClick());
   video.setVideoURI(Uri.fromFile(f));
   screen.setOnDismissListener(d->{video.stopPlayback();if(playing==video)playing=null;});
  }else{
   Button zoom=action(controls,"放大");zoom.setEnabled(false);
   SeekBar slider=new SeekBar(this);tint(slider);slider.setEnabled(false);
   layout.addView(slider,layout.indexOfChild(controls),new LinearLayout.LayoutParams(-1,dp(48)));
   Photo image=new Photo(zoom,slider,title);stage.addView(image,-1,-1);
   stage.setOnTouchListener(image::touch);
   new Thread(()->{
    try{
     android.graphics.drawable.Drawable pic=android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(f),(decoder,info,src)->{
      int longest=Math.max(info.getSize().getWidth(),info.getSize().getHeight());
      decoder.setTargetSampleSize(Math.max(1,(longest+3071)/3072));
     });
     runOnUiThread(()->{if(screen.isShowing()){image.setImageDrawable(pic);image.setContentDescription("图片预览，双指缩放，双击放大或还原");zoom.setEnabled(true);slider.setEnabled(true);image.change(1,0,0,0,0);if(pic instanceof android.graphics.drawable.Animatable)((android.graphics.drawable.Animatable)pic).start();}});
    }catch(Exception ex){runOnUiThread(()->zoom.setText("图片解码失败"));}
   }).start();
  }
  if(media.size()>1){
   Button next=action(controls,"下一项");next.setEnabled(pos<media.size()-1);next.setOnClickListener(v->{screen.dismiss();viewer(media,pos+1,choices);});
  }
  Button finishChoice=action(controls,"完成选择");style(finishChoice,true);finishChoice.setTextSize(14);finishChoice.setOnClickListener(v->screen.dismiss());
 }
 void result(File tmp,List<File> media,String caption,String url,String type){
  if(isFinishing()||isDestroyed()){clearTemp(tmp);return;}
  remember(url,media,caption,type);
  AlertDialog dialog=new AlertDialog.Builder(this).setCustomTitle(dialogHeading("选择保存内容 · "+media.size())).create();
  ScrollView scroll=new ScrollView(this);LinearLayout col=new LinearLayout(this);col.setOrientation(1);col.setPadding(dp(20),dp(8),dp(20),dp(8));scroll.addView(col);
  if(media.size()==1&&isVideo(media.get(0))){
   performance=text((reused?"缓存":"")+"媒体就绪 "+readyMs+" ms",12,teal);col.addView(performance);
  }
  if(!caption.isEmpty()){
   TextView desc=new TextView(this);desc.setText(caption);desc.setMaxLines(5);desc.setTextIsSelectable(true);col.addView(desc);
   Button copy=new Button(this);style(copy,false);copy.setText("复制文案");col.addView(copy);
   copy.setOnClickListener(v->{getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("文案",caption));copy.setText("已复制");});
  }
  ArrayList<CheckBox> choices=new ArrayList<>();
  CheckBox all=new CheckBox(this);all.setText("全选");all.setChecked(true);col.addView(all);
  for(File f:media){
   LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setBackground(panel(0xbdffffff,17));row.setPadding(dp(8),dp(8),dp(8),dp(8));add(col,row,-2,8);
   ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackground(panel(0x55ffffff,12));image.setClipToOutline(true);row.addView(image,dp(64),dp(64));
   CheckBox c=new CheckBox(this);choices.add(c);c.setChecked(true);c.setText(f.getName()+"\n"+String.format(Locale.ROOT,"%.2f MB",f.length()/1048576.0));row.addView(c,new LinearLayout.LayoutParams(0,-2,1));
   final int index=choices.size()-1;
   image.setContentDescription(isVideo(f)?"预览视频":"查看大图");
   image.setOnClickListener(v->viewer(media,index,choices));
   Button view=new Button(this);style(view,false);view.setText(isVideo(f)?"播放":"大图");view.setOnClickListener(v->image.performClick());row.addView(view);
   c.setOnClickListener(v->{for(CheckBox box:choices)if(!box.isChecked()){all.setChecked(false);return;}all.setChecked(true);});
  }
  new Thread(()->{
   for(int i=0;i<media.size();i++){
    if(!tmp.exists())break;
    File f=media.get(i);
    try{
     android.util.Size size=new android.util.Size(dp(64),dp(64));
     android.graphics.Bitmap bitmap=f.getName().matches("(?i).*\\.(mp4|mov|mkv|webm|avi|m4v|ts|flv)")?android.media.ThumbnailUtils.createVideoThumbnail(f,size,null):android.media.ThumbnailUtils.createImageThumbnail(f,size,null);
     if(i==0){
      ByteArrayOutputStream bytes=new ByteArrayOutputStream();
      Bitmap small=Bitmap.createScaledBitmap(bitmap,128,128,true);
      small.compress(Bitmap.CompressFormat.JPEG,83,bytes);
      String encoded=android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP);
      runOnUiThread(()->{if(dialog.isShowing())getPreferences(0).edit().putString("cover:"+url,encoded).apply();});
     }
     final int index=i;runOnUiThread(()->((ImageView)((LinearLayout)choices.get(index).getParent()).getChildAt(0)).setImageBitmap(bitmap));
    }catch(Exception ignored){}
   }
  }).start();
  all.setOnClickListener(v->{for(CheckBox c:choices)c.setChecked(all.isChecked());});
  dialog.setView(scroll);dialog.setButton(-1,"保存到相册",(DialogInterface.OnClickListener)null);
  dialog.setButton(-2,"取消",(d,i)->{});
  dialog.setOnDismissListener(d->{clearTemp(tmp);save.setEnabled(true);status.setText("已取消保存");});
  dialog.show();glass(dialog);
  viewer(media,0,choices);
  dialog.getButton(-1).setOnClickListener(v->{
   ArrayList<File> selected=new ArrayList<>();for(int i=0;i<media.size();i++)if(choices.get(i).isChecked())selected.add(media.get(i));
   if(selected.isEmpty()){Toast.makeText(this,"请至少选择一个文件",Toast.LENGTH_SHORT).show();return;}
   dialog.setOnDismissListener(null);dialog.dismiss();status.setText("正在写入相册…");
   new Thread(()->{
    int count=0;
    for(File f:selected)try{publish(f);count++;}catch(Exception ignored){}
    clearTemp(tmp);
    final int n=count;runOnUiThread(()->{save.setEnabled(true);status.setText("已保存 "+n+" / "+selected.size()+" 到相册 · 拾影"+(n<selected.size()?"，请检查存储空间":""));});
   }).start();
  });
 }
 @Override protected void onNewIntent(Intent intent){
  super.onNewIntent(intent);
  if(Intent.ACTION_SEND.equals(intent.getAction())&&intent.hasExtra(Intent.EXTRA_TEXT)){
   setIntent(intent);
   input.setText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT));
   if(save.isEnabled())status.setText("已接收新链接");
   else Toast.makeText(this,"新链接已填入，结束当前任务后可解析",Toast.LENGTH_SHORT).show();
  }
 }
 public void onCreate(Bundle b){
  super.onCreate(b);
  Window w=getWindow();w.setStatusBarColor(0xff92ccff);w.setNavigationBarColor(0xffdbe8ff);
  w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
  FrameLayout root=new FrameLayout(this);root.addView(new Sky(),-1,-1);
  ScrollView scroll=new ScrollView(this);root.addView(scroll,-1,-1);setContentView(root);
  box=new LinearLayout(this);box.setOrientation(1);box.setPadding(0,0,0,dp(24));scroll.addView(box);
  FrameLayout hero=new FrameLayout(this);box.addView(hero,-1,-2);
  ImageView art=new ImageView(this);
  art.setImageResource(getResources().getIdentifier("summer","drawable",getPackageName()));
  art.setAdjustViewBounds(true);art.setScaleType(ImageView.ScaleType.FIT_XY);
  hero.addView(art,new FrameLayout.LayoutParams(-1,-2));
  LinearLayout brand=new LinearLayout(this);brand.setOrientation(1);brand.setPadding(dp(23),dp(5),0,dp(18));
  hero.addView(brand,new FrameLayout.LayoutParams(-2,-2,Gravity.START|Gravity.CENTER_VERTICAL));
  TextView name=text("拾影",39,ink);name.setTypeface(null,1);name.setLetterSpacing(.09f);name.setShadowLayer(dp(4),0,dp(2),0xccffffff);brand.addView(name);
  TextView sub=text("视频与图片收藏",14,0xff284882);sub.setLetterSpacing(.05f);brand.addView(sub);
  Button history=new Button(this);style(history,false);history.setText("历史记录");
  LinearLayout.LayoutParams hl=new LinearLayout.LayoutParams(dp(108),dp(48));hl.topMargin=dp(14);brand.addView(history,hl);history.setOnClickListener(v->history());
  LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(17),0,dp(17),0);add(box,body,-2,-12);
  LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(15),dp(15),dp(15),dp(17));
  card.setBackground(panel(0xb9ffffff,28));add(body,card,-2,0);
  TextView label=text("✦  分享链接",16,ink);label.setTypeface(null,1);label.setPadding(dp(5),0,0,dp(10));card.addView(label);
  input=new EditText(this);input.setMinLines(3);input.setMaxLines(7);input.setGravity(Gravity.TOP);input.setHint("粘贴链接或分享文案");
  input.setTextSize(16);input.setTextColor(ink);input.setHintTextColor(0xff53678e);input.setBackground(panel(0xffebf2ff,18));input.setPadding(dp(16),dp(16),dp(16),dp(16));card.addView(input);
  if(Intent.ACTION_SEND.equals(getIntent().getAction()))input.setText(getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT));
  LinearLayout actions=new LinearLayout(this);add(card,actions,-2,10);
  action(actions,"粘贴").setOnClickListener(v->{ClipData data=getSystemService(ClipboardManager.class).getPrimaryClip();if(data!=null&&data.getItemCount()>0)input.setText(data.getItemAt(0).getText());});
  action(actions,"清空").setOnClickListener(v->input.setText(""));
  LinearLayout options=new LinearLayout(this);options.setGravity(Gravity.CENTER_VERTICAL);options.setPadding(dp(10),0,0,0);add(card,options,-2,10);
  options.addView(text("内容类型",15,ink),new LinearLayout.LayoutParams(0,-2,1));
  mode=new Spinner(this);mode.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"自动识别","视频","图集","封面","动态照片视频"}));options.addView(mode,dp(158),dp(52));
  save=new Button(this);save.setText("解析并预览");style(save,true);add(card,save,dp(56),9);
  stop=new Button(this);style(stop,false);stop.setText("停止解析");stop.setTextSize(17);stop.setTextColor(0xffa22f40);stop.setVisibility(View.GONE);add(card,stop,dp(56),9);
  stop.setOnClickListener(v->stopPreview());
  status=text("支持从其他应用直接分享到拾影",15,ink);status.setGravity(Gravity.CENTER);status.setPadding(dp(14),dp(16),dp(14),dp(16));status.setBackground(panel(0x99ffffff,21));add(body,status,-2,13);
  TextView tip=text("最近 15 件作品的记录和封面仅保存在本机\n请仅保存有权下载的公开内容",13,0xff3d4f81);tip.setGravity(Gravity.CENTER);tip.setLineSpacing(dp(4),1);add(body,tip,-2,16);
  save.setOnClickListener(v->{
   Matcher m=Pattern.compile("https?://[^\\s<>\"\\\\「」【】，。！？、\\[\\]“”]+").matcher(input.getText());
   if(!m.find()){status.setText("没有找到链接");return;}
   String url=m.group().replaceAll("[.,)）]+$","");
   LinkedHashSet<String> mediaLinks=new LinkedHashSet<>();
   boolean note=false;
   do{
    String candidate=m.group().replaceAll("[.,)）]+$","").replace("&amp;","&");
    String host=Uri.parse(candidate).getHost();
    if(host==null)continue;
    host=host.toLowerCase(Locale.ROOT);
    if(host.endsWith(".xhscdn.com")&&candidate.startsWith("https://"))mediaLinks.add(candidate);
    if(host.matches("(.+\\.)?(xiaohongshu\\.com|xhslink\\.(com|cn))"))note=true;
   }while(m.find());
   if(mediaLinks.size()>40){status.setText("每批最多支持 40 个媒体链接");return;}
   if(!mediaLinks.isEmpty()&&(note||mediaLinks.contains(url.replace("&amp;","&"))))url=String.join(" ",mediaLinks);
   else url=url.replace("&amp;","&");
   if(url.length()>30000){status.setText("链接过长，请分批解析");return;}
   Matcher xpost=Pattern.compile("(?i)^https?://(?:(?:www|mobile|m)\\.)?(?:x|twitter)\\.com/([A-Za-z0-9_]+/status/|i/web/status/)([0-9]{1,22})(?:/)?(?:[?#].*)?$").matcher(url);
   final String link=xpost.matches()?"https://x.com/"+xpost.group(1)+xpost.group(2):url;
   String type=new String[]{"auto","video","photo","cover","live"}[mode.getSelectedItemPosition()];
   getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
   startPreview(link,type);
  });
 }
 void startPreview(String link,String type){
   if(!save.isEnabled())return;
   started=SystemClock.elapsedRealtime();readyMs=headersMs=0;reused=false;performance=null;
   timedOut=false;cancelled=false;save.setEnabled(false);save.setVisibility(View.GONE);stop.setVisibility(View.VISIBLE);stop.setEnabled(true);
   status.setText("正在解析作品信息…");
   new Thread(()->{
    String text;
    try{text=download(link,type);}catch(Exception e){text="保存失败 · "+e.getMessage();}
    if(text==null)return;
    final String end=text;
    runOnUiThread(()->{endPreview(true);if(!cancelled)status.setText(end);});
   }).start();
 }
 static void copy(InputStream in,OutputStream out)throws IOException{
  byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
 }
 synchronized static void prepare(Main a,File dir)throws IOException{
  File flag=new File(dir,"ready");
  if(flag.exists())return;
  dir.mkdirs();
  try(ZipInputStream zip=new ZipInputStream(a.getAssets().open("engine.zip"))){
   ZipEntry e;
   while((e=zip.getNextEntry())!=null){
    if(a.cancelled)return;
    File f=new File(dir,e.getName());
    if(!f.getCanonicalPath().startsWith(dir.getCanonicalPath()+"/"))throw new IOException("组件路径异常");
    if(e.isDirectory())continue;
    f.getParentFile().mkdirs();
    try(FileOutputStream out=new FileOutputStream(f)){copy(zip,out);}
   }
  }
  flag.createNewFile();
 }
 String download(String url,String type)throws Exception{
  File dir=new File(getFilesDir(),"engine217");

  File tmp=new File(getCacheDir(),UUID.randomUUID().toString());tmp.mkdirs();
  boolean show=false;
  try{
  boolean hit=replay(tmp,url,type);
  if(hit)timing("cache-hit");
  else if(!directMp4(tmp,url,type)){
  if(cancelled)return "";
  prepare(this,dir);if(cancelled)return "";

  String lib=getApplicationInfo().nativeLibraryDir;
  ProcessBuilder pb=new ProcessBuilder(lib+"/libpython.so","-B","-X","utf8",dir+"/save.py",url,type,tmp.toString());
  pb.directory(dir);pb.redirectErrorStream(true);
  Map<String,String> env=pb.environment();
  env.put("LD_LIBRARY_PATH",dir+"/usr/lib:"+lib);env.put("PYTHONHOME",dir+"/usr");
  env.put("SSL_CERT_FILE",dir+"/usr/etc/tls/cert.pem");env.put("HOME",dir.toString());
  env.put("TMPDIR",getCacheDir().toString());env.put("SHIYING_ANDROID",lib);env.put("PYTHONPATH",dir.toString());
  runOnUiThread(()->status.setText("正在解析并缓存预览…"));
  if(cancelled)return "";
  java.lang.Process proc=pb.start();
  active=proc;monitor(proc,tmp);
  if(cancelled)proc.destroyForcibly();
  String last="组件启动失败";
  try(BufferedReader reader=new BufferedReader(new InputStreamReader(proc.getInputStream(),"UTF-8"))){
   String line;
   while((line=reader.readLine())!=null){
    if(line.startsWith("STEP ")){
     String step=line.substring(5);
     runOnUiThread(()->status.setText(step));
    }else if(!line.isEmpty())last=line;
   }
  }
  if(proc.waitFor()!=0||cancelled)return last;
  active=null;
  File video=new File(tmp,"track.mp4"),audio=new File(tmp,"track.m4a");
  if(audio.exists()){
   if(!video.exists())return "视频轨道未下载完成";
   runOnUiThread(()->status.setText("正在合并音视频…"));
   combine(video,audio,new File(tmp,"拾影-"+System.currentTimeMillis()+".mp4"));
   video.delete();audio.delete();
  }
  }
  ArrayList<File> items=new ArrayList<>();
  for(File f:tmp.listFiles()){
   if(!f.isFile()||!f.getName().matches("(?i).+\\.(jpg|jpeg|png|gif|webp|bmp|avif|heic|mp4|webm|mov|m4v|mkv|flv|avi|ts)")||f.getName().matches(".*\\.f[0-9]+\\..*"))continue;
   if(f.getName().matches("(?i).*\\.(png|jpg|jpeg|gif|bmp|webp|heic|avif)")){
    android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();
    opts.inJustDecodeBounds=true;
    android.graphics.BitmapFactory.decodeFile(f.toString(),opts);
    if(opts.outWidth<=1||opts.outHeight<=1)continue;
   }
   items.add(f);
  }
  if(items.isEmpty())return "没有可保存的有效媒体，可能仅返回了占位图";
  Collections.sort(items);
  File desc=new File(tmp,"caption.txt");
  String caption=desc.exists()?new String(java.nio.file.Files.readAllBytes(desc.toPath()),"UTF-8"):"";
  if(!hit&&!cancelled&&items.size()==1)retain(items.get(0),url,type,caption);
  timing("media-ready");
  runOnUiThread(()->{
   endPreview(cancelled);
   if(cancelled){clearTemp(tmp);return;}
   status.setText("解析完成");result(tmp,items,caption,url,type);});
  show=true;
  return null;
  }finally{
   java.lang.Process running=active;
   if(running!=null&&running.isAlive())running.destroyForcibly();
   if(!show)clearTemp(tmp);
  }
 }
 void combine(File video,File audio,File out)throws IOException{
  android.media.MediaExtractor[] src={new android.media.MediaExtractor(),new android.media.MediaExtractor()};
  android.media.MediaMuxer mux=new android.media.MediaMuxer(out.getPath(),0);
  try{
   int[] tracks=new int[2];
   for(int i=0;i<2;i++){
    src[i].setDataSource((i==0?video:audio).getPath());
    android.media.MediaFormat fmt=src[i].getTrackFormat(0);
    if(!fmt.getString("mime").startsWith(i==0?"video/":"audio/"))throw new IOException("音视频轨道不匹配");
    src[i].selectTrack(0);tracks[i]=mux.addTrack(fmt);
   }
   mux.start();
   java.nio.ByteBuffer buf=java.nio.ByteBuffer.allocateDirect(1024*1024);
   android.media.MediaCodec.BufferInfo info=new android.media.MediaCodec.BufferInfo();
   while(true){
    if(cancelled)throw new IOException("已停止解析");
    long a=src[0].getSampleTime(),b=src[1].getSampleTime();
    if(a<0&&b<0)break;
    int i=b<0||(a>=0&&a<=b)?0:1;
    long n=src[i].getSampleSize();
    if(n<0||n>33554432)throw new IOException("媒体帧大小异常");
    if(n>buf.capacity())buf=java.nio.ByteBuffer.allocateDirect((int)n);
    buf.clear();int size=src[i].readSampleData(buf,0);
    if(size<0)throw new IOException("媒体读取失败");
    info.set(0,size,src[i].getSampleTime(),src[i].getSampleFlags()&1);
    mux.writeSampleData(tracks[i],buf,info);src[i].advance();
   }
   mux.stop();
  }finally{for(android.media.MediaExtractor x:src)x.release();mux.release();}
 }
 void publish(File f)throws IOException{
   boolean video=f.getName().matches("(?i).*\\.(mp4|mov|mkv|webm|avi|m4v|ts|flv)");
   ContentValues c=new ContentValues();c.put("_display_name",f.getName());c.put("relative_path",video?"Movies/拾影":"Pictures/拾影");c.put("is_pending",1);
   String mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.getName().substring(f.getName().lastIndexOf('.')+1).toLowerCase(Locale.ROOT));
   if(mime!=null)c.put("mime_type",mime);
   ContentResolver cr=getContentResolver();Uri dest=cr.insert(video?MediaStore.Video.Media.EXTERNAL_CONTENT_URI:MediaStore.Images.Media.EXTERNAL_CONTENT_URI,c);
   if(dest==null)throw new IOException("无法写入下载目录");
   try{
    try(InputStream src=new FileInputStream(f);OutputStream out=cr.openOutputStream(dest)){copy(src,out);}
    c.clear();c.put("is_pending",0);if(cr.update(dest,c,null,null)!=1)throw new IOException("文件保存失败");
   }catch(Exception e){cr.delete(dest,null,null);throw e;}
 }
}

