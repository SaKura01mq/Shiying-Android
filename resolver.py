"""Local resolver for published media. No external parsing service."""
import json,re
from urllib.parse import urlsplit,urljoin
import requests
from douyin import identify,lookup,headers
from preview import check_page

def links(entry):
    return [u for u in (entry or {}).get('url_list',[]) if isinstance(u,str) and u.startswith(('https://','http://'))]

def playback(video):
    urls=[]
    for src in [video]+[b for b in video.get('bit_rate') or [] if isinstance(b,dict)]:
        urls.extend(links(src.get('play_addr')))
        urls.extend(links(src.get('play_addr_h264')))
    primary=[]
    share=[]
    for u in urls:
        p=urlsplit(u)
        if '/playwm/' not in p.path:
            primary.append(u)
        else:
            if p.hostname=='aweme.snssdk.com' and p.path=='/aweme/v1/playwm/' and p.scheme=='https':
                primary.append(p._replace(path='/aweme/v1/play/').geturl())
            share.append(u)
    return list(dict.fromkeys(primary))[:4]+list(dict.fromkeys(share))[:2]

def douyin_media(item):
    if (item.get('status') or {}).get('is_private'):raise ValueError('该作品不是公开作品')
    video=item.get('video') or {}
    images=item.get('images') or item.get('image_post_info',{}).get('images') or []
    pics=[links(i) or links(i.get('display_image')) for i in images if isinstance(i,dict)]
    live=[playback(i.get('video') or {}) for i in images if isinstance(i,dict)]
    return dict(title=item.get('desc') or '',video=playback(video),cover=links(video.get('cover')) or next(iter(pics),[]),
                prefer_photos=any(pics),photos=[p for p in pics if p],live=[p for p in live if p])

def ks_media(html):
    match=re.search(r'window[.]INIT_STATE\s*=\s*',html)
    if not match:return
    obj=json.JSONDecoder().raw_decode(html[match.end():])[0]
    posts=[v['photo'] for v in obj.values() if isinstance(v,dict) and isinstance(v.get('photo'),dict)]
    if len(posts)!=1:return
    post=posts[0]
    def sources(items):
        return [x['url'] for x in items or [] if isinstance(x,dict) and isinstance(x.get('url'),str)]
    return dict(title=post.get('caption') or '',video=sources(post.get('mainMvUrls')),
                cover=sources(post.get('coverUrls')) or sources(post.get('webpCoverUrls')),photos=[],live=[])

def page_media(url,html):
    p=urlsplit(url)
    host=p.hostname or ''
    ident=p.path.rstrip('/').split('/')[-1]
    if host in ('m.gifshow.com','v.m.chenzhongtech.com','m.kuaishou.com','v.kuaishou.com') and p.path.startswith('/fw/photo/'):
        return ks_media(html)
    if host=='xiaohongshu.com' or host.endswith('.xiaohongshu.com'):
        match=re.search(r'window\.(?:__INITIAL_STATE__|__INITIAL_SSR_STATE__)\s*=\s*',html)
        if not match:return
        payload=re.sub(r'(?<=:)undefined(?=[,}])','null',html[match.end():])
        data=json.JSONDecoder().raw_decode(payload)[0]
        note=(((data.get('note') or {}).get('noteDetailMap') or {}).get(ident) or {}).get('note')
        if not note:
            detail=data.get('noteData') or {}
            note=detail.get('data') or detail
            if note.get('noteId',note.get('id'))!=ident:return
        if note.get('noteId',ident)!=ident:return
        def urls(items):
            return list(dict.fromkeys('https:'+u if u.startswith('//') else u for u in items
                                      if isinstance(u,str) and u.startswith(('https://','http://','//'))))
        def streams(video):
            media=(video or {}).get('media') or video or {}
            tracks=media.get('stream') or {}
            links=[]
            for fmt in ('h264','h265','av1'):
                for track in tracks.get(fmt) or []:
                    links.append(track.get('masterUrl'))
                    links.extend(track.get('backupUrls') or [])
            return urls(links)
        photos,live=[],[]
        for im in note.get('imageList') or []:
            if not isinstance(im,dict):continue
            choices=[im.get('urlDefault'),im.get('url')]
            choices.extend(i.get('url') for i in im.get('infoList') or [] if isinstance(i,dict))
            choices.append(im.get('urlPre'))
            group=urls(choices)
            if group:photos.append(group)
            motion=streams(im)
            if motion:live.append(motion)
        videos=streams(note.get('video'))
        return dict(title=note.get('desc') or note.get('title') or '',video=videos,
                    cover=next(iter(photos),[]),photos=photos,live=live,
                    is_video=note.get('type')=='video' or bool(videos))
    if host=='kuaishou.com' or host.endswith('.kuaishou.com'):
        match=re.search(r'window\.__APOLLO_STATE__\s*=\s*',html)
        if not match:return
        obj=json.JSONDecoder().raw_decode(html[match.end():])[0]
        data=obj.get('defaultClient',obj)
        for item in data.values():
            if not isinstance(item,dict) or str(item.get('id'))!=ident or not item.get('photoUrl'):continue
            return dict(title=item.get('caption') or '',video=[item['photoUrl']],cover=[item['coverUrl']] if item.get('coverUrl') else [],photos=[],live=[])

def resolve(url,site,public):
    if site in ('douyin.com','iesdouyin.com'):
        ident,photo=identify(url,public)
        item=lookup(ident,photo,public)
        if item:return douyin_media(item)
        return
    for _ in range(6):
        p=public(url)
        if site=='kuaishou.com':
            if not (p.hostname in ('kuaishou.com','m.gifshow.com','v.m.chenzhongtech.com') or p.hostname.endswith('.kuaishou.com')):return
        elif not any(p.hostname==s or p.hostname.endswith('.'+s) for s in ('xiaohongshu.com','xhslink.com','xhslink.cn')):return
        check_page(url)
        with requests.get(url,headers=headers if site=='kuaishou.com' else None,stream=True,allow_redirects=False,timeout=12) as r:
            if r.is_redirect:
                url=urljoin(url,r.headers['Location'])
                continue
            check_page(url,r.status_code)
            r.raise_for_status()
            data=bytearray()
            for block in r.iter_content(65536):
                data.extend(block)
                if len(data)>4000000:break
            return page_media(url,data.decode('utf8','replace'))

def cache(info,mode,d,public,direct):
    if not info:return False
    if mode=='auto':
        mode='photo' if info.get('prefer_photos') else ('video' if info['video'] or info.get('is_video') else 'photo')
    if mode=='photo':groups=info['photos']
    elif mode=='live':groups=info['live']
    else:groups=[info[mode]]
    count=0
    for i,group in enumerate(groups[:40],1):
        for link in group[:6]:
            if not isinstance(link,str) or not link.startswith(('https://','http://')):continue
            kind='video' if mode in ('video','live') else 'image'
            name={'cover':'封面','photo':'图片','video':'视频','live':'动态照片'}[mode]
            if '/playwm/' in urlsplit(link).path:name='分享版'
            try:
                if direct(link,d,f'{name}-{i:02d}',kind,headers):
                    count+=1
                    break
            except (requests.RequestException,ValueError):continue
    if count:
        (d/'caption.txt').write_text(str(info['title'])[:5000],'utf8')
    return count>0
