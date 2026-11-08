import sqlite3, os, shutil
base = r"D:\Projects\DairyFarm V2\docs\demo\screenshots\phase11f"
src = os.path.join(base, "dairyfarm_farm_4fb87c1fd4fa4ee1bd34c66c503fcc52.db")
wal = src + "-wal"
work = os.path.join(base, "work.db")
shutil.copy2(src, work)
if os.path.exists(wal):
    shutil.copy2(wal, work + "-wal")
con = sqlite3.connect(work)
cur = con.cursor()
tables = [r[0] for r in cur.execute("select name from sqlite_master where type='table'").fetchall()]
print("invent_tables", [t for t in tables if "invent" in t.lower()])
print("cattle_tables", [t for t in tables if "cattle" in t.lower()][:10])
for t in tables:
    if t.lower() in ("inventory_items", "inventoryitem", "inventory_item") or "inventory_item" in t.lower():
        cols = [d[0] for d in cur.execute(f"pragma table_info({t})").fetchall()]
        # pragma returns cid,name,...
        cols = [r[1] for r in cur.execute(f"pragma table_info({t})").fetchall()]
        print("TABLE", t, "COLS", cols)
        for row in cur.execute(f"select * from {t}"):
            print(row)
# fallback: search all tables for cottonseed
for t in tables:
    try:
        cols = [r[1] for r in cur.execute(f"pragma table_info({t})").fetchall()]
        textcols = [c for c in cols if c.lower() in ("name","title","label")]
        if not textcols: continue
        q = f"select * from {t} where " + " or ".join([f"cast({c} as text) like '%11F%'" for c in textcols])
        rows = cur.execute(q).fetchall()
        if rows:
            print("HIT", t, cols)
            for r in rows: print(r)
    except Exception as e:
        pass
