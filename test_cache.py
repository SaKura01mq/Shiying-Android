from pathlib import Path
import tempfile,subprocess
s=Path("Main.java").read_text("utf8")
code="""import java.io.*;
class CacheCheck {
 File getCacheDir(){return new File(".");}
 void clearTemp(File f){if(f.isDirectory())for(File c:f.listFiles())clearTemp(c); f.delete();}
 boolean isVideo(File f){return f.getName().endsWith(".mp4");}
"""+s[s.index(" File replayDir()"):s.index(" boolean directMp4")]+"""
 public static void main(String[] args)throws Exception{
  CacheCheck a=new CacheCheck();
  File tmp=new File("out");tmp.mkdir();
  File f=new File("movie.mp4");
  try(FileOutputStream out=new FileOutputStream(f)){out.write(3);}
  a.retain(f,"url","auto","demo");f.delete();
  assert !a.replay(tmp,"other","auto");
  assert !a.replay(tmp,"url","cover");
  assert a.replay(tmp,"url","auto");
  assert new File(tmp,"movie.mp4").length()==1;
  a.clearTemp(tmp);tmp.mkdir();
  new File(a.replayDir(),"index").setLastModified(System.currentTimeMillis()-1801000);
  assert !a.replay(tmp,"url","auto");
  assert !a.replayDir().exists();
 }
}
"""
with tempfile.TemporaryDirectory(dir='.') as d:
 Path(d,'CacheCheck.java').write_text(code,'utf8')
 for exe,args in [('javac',['-encoding','UTF-8','CacheCheck.java']),('java',['-ea','CacheCheck'])]:
  p=subprocess.run([exe,*args],cwd=d,creationflags=subprocess.CREATE_NO_WINDOW,capture_output=True)
  assert not p.returncode,p.stderr
print("cache tests OK")
