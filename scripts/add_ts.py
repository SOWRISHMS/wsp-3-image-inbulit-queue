import re
with open('clients/client.py', 'r', encoding='utf-8') as f:
    c = f.read()
c = re.sub('print\\((f?)"(\\[SERVER\\])', 'print(f"[{time.strftime(\\\'%H:%M:%S\\\')}] \\2', c)
c = re.sub('print\\((f?)"(\\\\n\\[SERVER\\])', 'print(f"\\\\n[{time.strftime(\\\'%H:%M:%S\\\')}] [SERVER]', c)
c = re.sub('print\\((f?)"(\\[CLIENT\\])', 'print(f"[{time.strftime(\\\'%H:%M:%S\\\')}] \\2', c)
c = re.sub('print\\((f?)"(\\\\n\\[CLIENT\\])', 'print(f"\\\\n[{time.strftime(\\\'%H:%M:%S\\\')}] [CLIENT]', c)
with open('clients/client.py', 'w', encoding='utf-8') as f:
    f.write(c)
