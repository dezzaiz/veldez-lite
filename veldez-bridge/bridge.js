const http = require("http");
const fs = require("fs");
const path = require("path");
const { exec } = require("child_process");

const PORT = process.env.SERVER_PORT || process.env.PORT || 3000;
const BRIDGE_TOKEN = "GANTI_TOKEN_RAHASIA_DISINI";
const WORKSPACE_DIR = path.resolve(process.cwd(), "workspace");

if (!fs.existsSync(WORKSPACE_DIR)) fs.mkdirSync(WORKSPACE_DIR, { recursive: true });

function safePath(rel = ".") {
  const clean = String(rel || ".").replace(/^\/+/, "");
  const target = path.resolve(WORKSPACE_DIR, clean);
  if (target !== WORKSPACE_DIR && !target.startsWith(WORKSPACE_DIR + path.sep)) {
    throw new Error("Akses di luar workspace ditolak");
  }
  return target;
}

function truncate(str, max = 16000) {
  const s = String(str || "");
  return s.length <= max ? s : s.slice(0, max) + "\n...[truncated]";
}

function handleTool(tool, args = {}) {
  return new Promise((resolve) => {
    try {
      if (tool === "run_command") {
        const cmd = String(args.command || "").trim();
        if (!cmd) return resolve({ output: "command kosong", isError: true });
        exec(cmd, { cwd: WORKSPACE_DIR, timeout: 30000, maxBuffer: 1024 * 1024 }, (err, stdout, stderr) => {
          const combined = [stdout, stderr].filter(Boolean).join("\n");
          const code = err && typeof err.code === "number" ? err.code : err ? 1 : 0;
          resolve({
            output: truncate(combined ? `${combined}\n[exit ${code}]` : `(exit ${code}, no output)`),
            isError: code !== 0
          });
        });
        return;
      }

      if (tool === "list_dir") {
        const dir = safePath(args.path || ".");
        const entries = fs.readdirSync(dir, { withFileTypes: true }).map((d) => (d.isDirectory() ? `${d.name}/` : d.name));
        return resolve({ output: entries.length ? entries.join("\n") : "(kosong)", isError: false });
      }

      if (tool === "read_file") {
        const file = safePath(args.path);
        return resolve({ output: truncate(fs.readFileSync(file, "utf8")), isError: false });
      }

      if (tool === "write_file") {
        const file = safePath(args.path);
        fs.mkdirSync(path.dirname(file), { recursive: true });
        fs.writeFileSync(file, String(args.content || ""), "utf8");
        return resolve({ output: `Berhasil menulis ${path.relative(WORKSPACE_DIR, file)}`, isError: false });
      }

      if (tool === "edit_file") {
        const file = safePath(args.path);
        const oldText = String(args.old_text || "");
        const newText = String(args.new_text || "");
        const content = fs.readFileSync(file, "utf8");
        if (!content.includes(oldText)) return resolve({ output: "old_text tidak ditemukan", isError: true });
        fs.writeFileSync(file, content.replace(oldText, newText), "utf8");
        return resolve({ output: `Berhasil mengedit ${path.relative(WORKSPACE_DIR, file)}`, isError: false });
      }

      if (tool === "search_files") {
        const query = String(args.query || "").toLowerCase();
        const hits = [];
        function walk(dir) {
          for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
            if (entry.name === "node_modules" || entry.name === ".git") continue;
            const full = path.join(dir, entry.name);
            if (entry.isDirectory()) walk(full);
            else if (fs.statSync(full).size < 512000) {
              const lines = fs.readFileSync(full, "utf8").split("\n");
              lines.forEach((line, idx) => {
                if (hits.length < 100 && line.toLowerCase().includes(query)) {
                  hits.push(`${path.relative(WORKSPACE_DIR, full)}:${idx + 1}: ${line.trim()}`);
                }
              });
            }
          }
        }
        walk(WORKSPACE_DIR);
        return resolve({ output: hits.length ? truncate(hits.join("\n")) : "Tidak ada kecocokan.", isError: false });
      }

      resolve({ output: `Tool tidak dikenal: ${tool}`, isError: true });
    } catch (e) {
      resolve({ output: `Error: ${e.message}`, isError: true });
    }
  });
}

const server = http.createServer((req, res) => {
  if (req.method === "GET" && req.url === "/health") {
    res.writeHead(200, { "Content-Type": "application/json" });
    return res.end(JSON.stringify({ ok: true, workspace: WORKSPACE_DIR }));
  }

  if (req.method === "POST" && req.url === "/tool") {
    const auth = req.headers.authorization || "";
    if (BRIDGE_TOKEN && auth !== `Bearer ${BRIDGE_TOKEN}`) {
      res.writeHead(401, { "Content-Type": "application/json" });
      return res.end(JSON.stringify({ output: "Unauthorized", isError: true }));
    }
    let body = "";
    req.on("data", (c) => (body += c));
    req.on("end", async () => {
      try {
        const parsed = JSON.parse(body || "{}");
        const result = await handleTool(parsed.tool, parsed.args);
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end(JSON.stringify(result));
      } catch (e) {
        res.writeHead(400, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ output: e.message, isError: true }));
      }
    });
    return;
  }

  res.writeHead(404);
  res.end("Not Found");
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`Veldez Pterodactyl Bridge listening on port ${PORT}`);
});
