import pg from "../../backend/node_modules/pg/lib/index.js";
import fs from "fs";
import path from "path";
import { fileURLToPath } from "url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../../backend");
const env = fs.readFileSync(path.join(root, ".env"), "utf8");
const m = env.match(/DATABASE_URL=(.+)/);
const client = new pg.Client({ connectionString: m[1].trim() });
await client.connect();
const r = await client.query(
  `select left(id::text, 8) as id8, name, address
   from farms
   where deleted_at is null
   order by created_at desc
   limit 10`,
);
console.log(JSON.stringify(r.rows, null, 2));
await client.end();
