import os
import re
import ast

def remove_java_comments(text):
    pattern = re.compile(
        r'(?P<string>"(?:\\.|[^"\\])*")|'
        r'(?P<char>\'(?:\\.|[^\'\\])*\')|'
        r'(?P<line_comment>//[^\n]*)|'
        r'(?P<block_comment>/\*[\s\S]*?\*/)'
    )
    def replacer(match):
        if match.group('string') or match.group('char'):
            return match.group(0)
        else:
            return ''
    
    cleaned = pattern.sub(replacer, text)
    # remove completely empty lines that were left by comments
    lines = [line for line in cleaned.split('\n') if line.strip() != '']
    return '\n'.join(lines) + '\n'

def remove_python_comments(filepath):
    with open(filepath, 'r', encoding='utf-8') as f:
        source = f.read()
    
    parsed = ast.parse(source)
    
    for node in ast.walk(parsed):
        if not isinstance(node, (ast.FunctionDef, ast.ClassDef, ast.AsyncFunctionDef, ast.Module)):
            continue
        if not len(node.body):
            continue
        if not isinstance(node.body[0], ast.Expr):
            continue
        if not hasattr(node.body[0], 'value') or not isinstance(node.body[0].value, (ast.Str, ast.Constant)):
            continue
        if isinstance(node.body[0].value, ast.Constant) and not isinstance(node.body[0].value.value, str):
            continue
        node.body = node.body[1:]
        
    new_source = ast.unparse(parsed)
    with open(filepath, 'w', encoding='utf-8') as f:
        f.write(new_source + '\n')

for root, _, files in os.walk('.'):
    for f in files:
        if f.endswith('.java'):
            path = os.path.join(root, f)
            with open(path, 'r', encoding='utf-8') as file:
                content = file.read()
            clean = remove_java_comments(content)
            with open(path, 'w', encoding='utf-8') as file:
                file.write(clean)
            print(f"Cleaned {path}")
            
        elif f.endswith('.py') and f != 'strip_comments.py':
            path = os.path.join(root, f)
            try:
                remove_python_comments(path)
                print(f"Cleaned {path}")
            except Exception as e:
                print(f"Failed {path}: {e}")
