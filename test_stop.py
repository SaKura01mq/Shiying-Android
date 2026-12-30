from pathlib import Path
import tempfile,subprocess as sp
s=Path("Main.java").read_text("utf8")
methods=s[s.index(" volatile boolean cancelled;"):s.index(" long started;")]
assert "now-last>=45000" in methods
src="""import java.io.*;
public class Check {
 java.net.HttpURLConnection transfer;
 static class SystemClock {
  static long now;
  static long elapsedRealtime(){return now;}
  static void sleep(int ms){now+=ms;try{Thread.sleep(5);}catch(Exception ex){}}
 }
 static class View {
  static int VISIBLE=0,GONE=8;
  boolean enabled;String label;
  void setText(String s){label=s;}
  void setEnabled(boolean b){enabled=b;}
  void setVisibility(int n){}
 }
 View stop=new View(),save=new View(),status=new View();
 void runOnUiThread(Runnable r){r.run();}
"""+methods+"""
 public static void main(String[] args)throws Exception{
  if(args.length>0){while(System.in.read()!=-1){}return;}
  for(boolean timeout:new boolean[]{false,true}){
   Check c=new Check();
   Process proc=new ProcessBuilder(System.getProperty("java.home")+"/bin/java","Check","worker").start();
   c.active=proc;
   File cache=new File("cache");cache.mkdir();if(timeout)c.monitor(proc,cache);else c.stopPreview();
   if(!proc.waitFor(5,java.util.concurrent.TimeUnit.SECONDS)){proc.destroyForcibly();throw new AssertionError();}
   c.endPreview(true);
   if(!c.cancelled||c.timedOut!=timeout||!c.save.enabled||c.active!=null)throw new AssertionError();
   if(timeout&&SystemClock.now!=45000)throw new AssertionError();
   System.out.println(timeout?"timeout OK":"cancel OK");
  }
 }
}
"""
with tempfile.TemporaryDirectory(dir='.') as d:
 Path(d,"Check.java").write_text(src,"utf8")
 for command in [["javac","-encoding","UTF-8","Check.java"],["java","Check"]]:
  result=sp.run(command,cwd=d,creationflags=sp.CREATE_NO_WINDOW,capture_output=True);print(result.stdout,result.stderr);result.check_returncode()


