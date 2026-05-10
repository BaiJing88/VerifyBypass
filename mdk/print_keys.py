import sqlite3

db = r'C:\Users\Administrator\Desktop\750\baritone-master\mdk\verifybypass-server\verifybypass.db'
conn = sqlite3.connect(db)
c = conn.cursor()

print('===== 天卡 (1天) =====')
c.execute("SELECT key_code FROM licenses WHERE days=1 AND status='ACTIVE' AND id>=24 ORDER BY id")
for i, row in enumerate(c.fetchall(), 1):
    print(f'{i}. {row[0]}')

print()
print('===== 周卡 (7天) =====')
c.execute("SELECT key_code FROM licenses WHERE days=7 AND status='ACTIVE' ORDER BY id")
for i, row in enumerate(c.fetchall(), 1):
    print(f'{i}. {row[0]}')

print()
print('===== 月卡 (30天) =====')
c.execute("SELECT key_code FROM licenses WHERE days=30 AND status='ACTIVE' ORDER BY id")
for i, row in enumerate(c.fetchall(), 1):
    print(f'{i}. {row[0]}')

conn.close()
