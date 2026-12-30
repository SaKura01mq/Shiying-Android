import json,re
from urllib.parse import urlsplit,urljoin,parse_qs
import requests

headers={'User-Agent':'Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36'}

def identify(url,public):
    for _ in range(6):
        p=public(url)
        if not any(p.hostname==x or p.hostname.endswith('.'+x) for x in ('douyin.com','iesdouyin.com')):break
        m=re.search(r'/(video|note|slides)/(\d{12,22})(?:/|$)',p.path)
        if m:return m[2],m[1]!='video'
        modal=parse_qs(p.query).get('modal_id',[''])[0]
        if re.fullmatch(r'\d{12,22}',modal):return modal,False
        with requests.get(url,headers=headers,allow_redirects=False,stream=True,timeout=10) as r:
            if not r.is_redirect:break
            url=urljoin(url,r.headers['Location'])
    raise ValueError('未识别到抖音作品编号，请重新复制单条作品的分享链接')

def extract(html,ident):
    marker=html.find('_ROUTER_DATA')
    if marker<0:return
    data=json.JSONDecoder().raw_decode(html[html.index('{',marker):])[0]
    for block in data.get('loaderData',{}).values():
        if not isinstance(block,dict):continue
        for name in ('videoInfoRes','noteInfoRes'):
            for item in (block.get(name) or {}).get('item_list') or []:
                if str(item.get('aweme_id'))==ident:return item

def lookup(ident,photo,public):
    kind='note' if photo else 'video'
    url=f'https://www.iesdouyin.com/share/{kind}/{ident}/'
    public(url)
    with requests.get(url,headers=headers,allow_redirects=False,timeout=15) as r:
        r.raise_for_status()
        return extract(r.content.decode('utf8','replace'),ident)

