import os
if os.environ.get('SHIYING_ANDROID'):
    from media_net import install
    install()
