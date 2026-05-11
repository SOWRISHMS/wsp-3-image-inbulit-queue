import re
with open('clients/client.py', 'r', encoding='utf-8') as f:
    c = f.read()
if 'import datetime' not in c:
    c = c.replace('import time', 'import time\nimport datetime')
c = re.sub('time\\.strftime\\(\\\\?[\'\\"]%H:%M:%S\\\\?[\'\\"]\\)', "datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]", c)
with open('clients/client.py', 'w', encoding='utf-8') as f:
    f.write(c)
