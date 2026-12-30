import json,os,sys,re,ipaddress,socket,shutil,subprocess,requests
from pathlib import Path
from urllib.parse import urlsplit
android=os.getenv('SHIYING_ANDROID')
if android and os.name=="posix":
    # Android closes stdin on cancellation. Keep downloader children in our own group.
    import threading,signal
    def watch_parent():
        while os.read(0,1):pass
        if os.getpgrp()==os.getpid():
            os.killpg(os.getpid(),signal.SIGKILL)
        os._exit(1)
    if os.getpgrp()!=os.getpid():os.setpgid(0,0)
    threading.Thread(target=watch_parent,daemon=True).start()
root=Path(__file__).resolve().parent
domains='bilibili.com b23.tv douyin.com iesdouyin.com kuaishou.com xiaohongshu.com xhslink.com xhslink.cn weibo.com weibo.cn zhihu.com youtube.com youtu.be youtube-nocookie.com instagram.com tiktok.com twitter.com x.com pinterest.com pin.it vimeo.com reddit.com facebook.com fb.watch fb.com ixigua.com acfun.cn douban.com tumblr.com'.split()
types='jpg jpeg png gif webp bmp avif heic mp4 webm mov m4v mkv flv avi ts'.split()

def public(u):
    p=urlsplit(u)
    if p.scheme not in ('http','https') or not p.hostname or p.username!=None or p.port not in (None,80,443) or any(c in u for c in '"\\\r\n'):
        raise ValueError('请粘贴公开的 HTTP 或 HTTPS 链接')
    if any(not ipaddress.ip_address(a[4][0]).is_global and not (ipaddress.ip_address(a[4][0]) in ipaddress.ip_network("198.18.0.0/15") and re.search("[a-zA-Z]",p.hostname) and (android or requests.utils.get_environ_proxies(u))) for a in socket.getaddrinfo(p.hostname,443)):
        raise ValueError('仅接受公网地址')
    return p

def direct(u,d,name='拾影',kind='auto',headers=None):
    for i in range(7):
        public(u)
        with requests.get(u,headers=headers,stream=True,timeout=25,allow_redirects=False) as r:
            if r.is_redirect:
                u=requests.compat.urljoin(u,r.headers['Location'])
                continue
            r.raise_for_status()
            mime=r.headers.get('Content-Type','').split(';')[0].lower()
            if kind in ('photo','cover','image') and not mime.startswith('image/'):return False
            if kind=='video' and not mime.startswith('video/'):return False
            ext={'heif':'heic','quicktime':'mov','x-matroska':'mkv','x-msvideo':'avi','x-flv':'flv'}.get(mime.split('/')[-1],mime.split('/')[-1])
            if not mime.startswith(('image/','video/')) or ext not in types:return False
            with (d/'media.part').open('wb') as f:
                for block in r.iter_content(131072):f.write(block)
            if not (d/'media.part').stat().st_size:return False
            if ext=='heic':
                with (d/'media.part').open('rb') as f:
                    if f.read(8)[4:]!=b'ftyp':return False
            if ext=='mp4':
                with (d/'media.part').open('rb') as f:
                    if b'ftyp' not in f.read(64):return False
            (d/'media.part').rename(d/(name+'.'+ext))
            return True
    raise ValueError('链接跳转次数过多')

def files(d):
    return [p for p in d.rglob('*') if p.suffix.lower()[1:] in types and p.is_file() and p.stat().st_size and not re.search(r'\.f\d+\.',p.name)]


u,mode,path=sys.argv[1:]
d=Path(path)
try:
    from media_net import normalize
    from media_net import xhs_media
    batch=xhs_media(u)
    if batch:
        if mode=='live':raise ValueError('动态照片模式需要笔记链接')
        d.mkdir(parents=True,exist_ok=True)
        for index,address in enumerate(batch,1):
            print(f'STEP 正在获取小红书媒体 {index}/{len(batch)}',flush=True)
            for attempt in range(2):
                try:
                    ok=direct(address,d,f'小红书-{index:02}',mode)
                    if ok:break
                except requests.RequestException as exc:
                    if exc.response is not None and 400<=exc.response.status_code<500:break
                except ValueError:break
                if not attempt:print(f'STEP 正在重试第 {index} 项',flush=True)
            if mode=='cover' and files(d):break
        count=len(files(d))
        if not count:raise ValueError('小红书未返回所选类型的有效媒体，请检查链接或重新分享。')
        if mode!='cover' and count<len(batch):
            (d/'caption.txt').write_text(f'成功获取 {count}/{len(batch)} 项，其余链接不可用或类型不符。','utf8')
        print(f'已缓存 {count} 个文件')
        sys.exit(0)
    p=urlsplit(u)
    if not p.hostname or p.username is not None or p.port not in (None,80,443) or p.scheme not in ('http','https'):raise ValueError('请粘贴有效的公开链接')
    site=next((s for s in domains if p.hostname==s or p.hostname.endswith('.'+s)),None)
    if p.hostname in ('m.gifshow.com','v.m.chenzhongtech.com') and p.path.startswith('/fw/photo/'):site='kuaishou.com'
    u=normalize(u,site,public,requests.get)
    p=public(u)
    d.mkdir(parents=True,exist_ok=True)
    dy=site in ('douyin.com','iesdouyin.com')
    if dy or site in ('xiaohongshu.com','xhslink.com','xhslink.cn','kuaishou.com'):
        from resolver import resolve,cache
        try:
            if cache(resolve(u,site,public),mode,d,public,direct):
                print('已缓存 '+str(len(files(d)))+' 个文件')
                sys.exit(0)
        except (requests.RequestException,KeyError,TypeError,AttributeError,json.JSONDecodeError):pass
    if mode=='live':raise ValueError('未获取到可用的动态照片视频，试试图集模式。')
    login_required=unavailable=network_error=False
    done=False
    if not site:
        try:done=direct(u,d,kind=mode)
        except requests.RequestException:pass
    if not done:
        v=['yt_dlp','--ignore-config','--no-playlist','--windows-filenames','--no-cache-dir','--socket-timeout','18','--retries','2','--extractor-retries','1','--ffmpeg-location',str(root/'bin'),'--merge-output-format','mp4','-S','ext:mp4:m4a','-o','%(title).90s [%(id)s].%(ext)s']
        if android:
            v=v[:v.index('--ffmpeg-location')]+['-f','b[ext=mp4]/b','--js-runtimes','quickjs:'+str(Path(android)/'libqjs.so'),'-o','%(title).70s [%(id)s].%(ext)s']
            if mode in ('auto','video'):
                v[v.index('-f')+1]='b[ext=mp4]/(bv[ext=mp4][vcodec^=avc],ba[ext=m4a])/b'
                v[-1]='track.%(ext)s'
        elif shutil.which('node'):
            v+=['--js-runtimes','node']
        v+=['--print','before_dl:STEP 正在下载媒体…','--print-to-file','before_dl:%(.{title,description})j',str(d/'caption.json'),'--no-simulate']
        if mode=='cover':
            v+=['--skip-download','--write-thumbnail','--ignore-no-formats-error']
        g=['gallery_dl','--config-ignore','--range','1-40','-D',str(d)]
        if site in ('xiaohongshu.com','xhslink.com','xhslink.cn'):
            g=v+['--skip-download','--write-all-thumbnails','--ignore-no-formats-error','--playlist-end','1']
        python=str(Path(android)/'libpython.so' if android else root/'runtime/python.exe')
        order=[g,v] if site in 'instagram.com x.com twitter.com pinterest.com pin.it reddit.com weibo.cn weibo.com'.split() else [v,g]
        for args in {'video':[v],'photo':[g],'auto':order,'cover':[v]}[mode]:
            print('STEP '+('正在解析视频和封面…' if args is v else '正在解析图集…'),flush=True)
            command=[str(root/'bili.py'),*args[1:]] if args is v and site in ('b23.tv','bilibili.com') else ['-m',*args]
            result=subprocess.run([python,'-B','-X','utf8',*command,'--',u],cwd=d,stdout=None if android else subprocess.DEVNULL,stderr=subprocess.PIPE,timeout=900,creationflags=0 if android else subprocess.CREATE_NO_WINDOW)
            if result.returncode and any(word in result.stderr.lower() for word in (b'only works when logged-in',b'login required',b'log in to',b'sign in to',b'requires authentication',b'only available for registered users',b'logged in to')):
                login_required=True
            if result.returncode:
                reason=result.stderr.lower()
                unavailable|=any(x in reason for x in (b'unavailable',b'private video',b'not available in your country'))
                network_error|=any(x in reason for x in (b'timed out',b'connection reset',b'network is unreachable',b'sslerror',b'failed to resolve'))
            if args is v and result.returncode and (d/'track.mp4').exists():
                raise ValueError('音视频未完整下载，请稍后重试')
            if files(d):break
    if not files(d):
        from preview import preview
        try:preview(u,mode,d,public,direct,requests)
        except requests.RequestException:
            if not dy and not login_required:raise
        if login_required and not files(d):
            raise ValueError('平台要求登录才能访问这项内容。可尝试选择“封面”查看公开图片。' if mode!='cover' else '平台要求登录，未能获取公开封面。')
        if unavailable and not files(d):raise ValueError('平台未公开此作品，可能已删除、受地区限制或需要登录。')
        if network_error and not files(d):raise ValueError('未能连接到媒体服务器，请检查手机网络后再试。')
        if dy and not files(d):
            raise ValueError('抖音未返回可用媒体。请确认作品公开且链接有效，部分作品有登录或下载限制。')
    if (d/'caption.json').exists():
        try:
            info=json.loads((d/'caption.json').read_text('utf8').splitlines()[0])
            text=(info.get('description') or '').strip()
            if text in ('','-','www'):text=info.get('title') or ''
            (d/'caption.txt').write_text(text[:5000],'utf8')
        except (ValueError,IndexError,AttributeError):pass
    found=files(d)
    if not found:raise ValueError('未获取到媒体。请检查链接是否公开，或尝试切换视频 / 图集。平台可能要求登录或限制下载。')
    print('已保存 '+str(len(found))+' 个文件')
except socket.gaierror:
    print('域名未解析到可用公网地址，请检查手机网络后重试。')
    sys.exit(1)
except subprocess.TimeoutExpired:
    print('媒体下载超时，请重试。')
    sys.exit(1)
except requests.RequestException as e:
    print('平台连接失败，请检查网络或稍后重试。'+type(e).__name__)
    sys.exit(1)
except ValueError as e:
    print(str(e)[:140])
    sys.exit(1)
except Exception as e:
    print('保存失败，请检查网络和磁盘空间。'+type(e).__name__)
    sys.exit(1)
