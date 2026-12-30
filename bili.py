from urllib.parse import urlsplit
import yt_dlp
from yt_dlp.extractor.bilibili import BilibiliBaseIE

original=BilibiliBaseIE.extract_formats
def prefer_https(self,info):
    dash=info.get('dash') or {}
    for kind in ('video','audio'):
        for track in dash.get(kind) or []:
            urls=[track.get('baseUrl') or track.get('base_url')]+(track.get('backupUrl') or track.get('backup_url') or [])
            for u in urls:
                if not u:continue
                parsed=urlsplit(u)
                if parsed.scheme=='https' and parsed.port in (None,443) and (parsed.hostname or '').endswith(('.bilivideo.com','.bilivideo.cn')):
                    track['baseUrl']=u
                    break
    return original(self,info)

BilibiliBaseIE.extract_formats=prefer_https
yt_dlp.main()
