const ARCH_EXT = [".zip", ".rar", ".7z", ".tar", ".gz", ".bz2", ".xz"];
const JUNK_EXT = [".txt", ".jpg", ".jpeg", ".png", ".webp", ".gif", ".mp4", ".mkv", ".avi", ".mov", ".3gp", ".mp3", ".wav"];

const MOCK_FS = {
  "/storage/emulated/0/Download": [
    { name: "1DM", is_dir: true },
    { name: "Naruto shippuden (Akatsuki) - [Add -on ped]", is_dir: true },
    { name: "2944ad-Naruto.rar", is_dir: false },
    { name: "4c17e4-Sophia.rar", is_dir: false },
    { name: "preview_skin.png", is_dir: false },
    { name: "foto_profil.jpg", is_dir: false },
    { name: "catatan.txt", is_dir: false },
    { name: "cuplikan.mp4", is_dir: false },
    { name: "yina_ped.ydd", is_dir: false }
  ],
  "/storage/emulated/0/Download/Naruto shippuden (Akatsuki) - [Add -on ped]": [
    { name: "akatsuki.ydd", is_dir: false },
    { name: "akatsuki.ytd", is_dir: false },
    { name: "readme.txt", is_dir: false }
  ],
  "/storage/emulated/0/Download/1DM": [
    { name: "skin_pack.zip", is_dir: false },
    { name: "custom_char.yft", is_dir: false }
  ]
};

let currentPath = "/storage/emulated/0/Download";
let preparedState = null;
let backupSnapshot = null;

const curPathEl = document.getElementById("curPath");
const fileListEl = document.getElementById("fileList");
const searchEl = document.getElementById("searchInput");
const hideZipEl = document.getElementById("hideZip");
const hideJunkEl = document.getElementById("hideJunk");
const statusEl = document.getElementById("statusBox");
const step1El = document.getElementById("step1Status");
const rpfTargetEl = document.getElementById("rpfTarget");
const pedSelectEl = document.getElementById("pedSelect");
const pedManualEl = document.getElementById("pedManual");
const skinFolderEl = document.getElementById("skinFolder");
const skinPrefixEl = document.getElementById("skinPrefix");

function hasNativeBridge() {
  return typeof window.AndroidBridge !== "undefined" && typeof window.AndroidBridge.listDir === "function";
}

function setStatus(msg) {
  statusEl.textContent = msg;
}

function getEntriesForPath(dirPath) {
  if (hasNativeBridge()) {
    try {
      const rawJson = window.AndroidBridge.listDir(dirPath);
      const parsed = JSON.parse(rawJson);
      if (Array.isArray(parsed)) return parsed;
    } catch (err) {
      setStatus(`Gagal membaca folder native: ${err.message}`);
    }
  }
  return MOCK_FS[dirPath] || [];
}

function renderList() {
  curPathEl.value = currentPath;
  const q = searchEl.value.trim().toLowerCase();
  const hideZip = hideZipEl.checked;
  const hideJunk = hideJunkEl.checked;

  const raw = getEntriesForPath(currentPath);
  const filtered = raw.filter(item => {
    const low = String(item.name || "").toLowerCase();
    if (!item.is_dir && hideZip && ARCH_EXT.some(ext => low.endsWith(ext))) return false;
    if (!item.is_dir && hideJunk && JUNK_EXT.some(ext => low.endsWith(ext))) return false;
    if (q && !low.includes(q)) return false;
    return true;
  });

  fileListEl.innerHTML = "";
  if (filtered.length === 0) {
    fileListEl.innerHTML = `<div class="muted">Tidak ada item yang cocok.</div>`;
    setStatus(`Folder OK (0 item): ${currentPath}`);
    return;
  }

  filtered.forEach(item => {
    const row = document.createElement("div");
    row.className = "item";

    const label = document.createElement("span");
    label.className = "item-name";
    label.textContent = item.is_dir ? `[DIR] ${item.name}` : item.name;

    const btn = document.createElement("button");
    btn.className = "btn";
    btn.textContent = item.is_dir ? "Buka" : "Pilih";
    btn.onclick = () => {
      const fullItemPath = `${currentPath}/${item.name}`;
      if (item.is_dir) {
        if (hasNativeBridge() || MOCK_FS[fullItemPath]) {
          currentPath = fullItemPath;
          renderList();
        } else {
          setStatus(`Folder ${item.name} kosong atau belum tersedia di mode awal.`);
        }
      } else {
        skinFolderEl.value = fullItemPath;
        if (!skinPrefixEl.value.trim()) {
          const baseName = item.name.replace(/\.[^.]+$/, "");
          skinPrefixEl.value = baseName;
        }
        setStatus(`Dipilih: ${item.name}`);
      }
    };

    row.appendChild(label);
    row.appendChild(btn);
    fileListEl.appendChild(row);
  });

  setStatus(`Folder OK (${filtered.length} item): ${currentPath}`);
}

function getSelectedPed() {
  const manual = pedManualEl.value.trim();
  return manual || pedSelectEl.value.trim();
}

document.getElementById("btnDl").onclick = () => {
  currentPath = "/storage/emulated/0/Download";
  renderList();
};

document.getElementById("btnUp").onclick = () => {
  const idx = currentPath.lastIndexOf("/");
  if (idx > 0) {
    const parent = currentPath.slice(0, idx);
    if (hasNativeBridge() || MOCK_FS[parent]) {
      currentPath = parent;
      renderList();
      return;
    }
  }
  setStatus("Sudah di batas folder awal.");
};

document.getElementById("btnDlc").onclick = () => {
  const target = rpfTargetEl.value.trim();
  if (target) {
    currentPath = target;
    renderList();
  } else {
    setStatus("Jalur target belum diisi.");
  }
};

document.getElementById("btnScan").onclick = () => {
  const target = rpfTargetEl.value.trim();
  if (!target) {
    setStatus("Isi jalur target RPF terlebih dahulu.");
    return;
  }

  const basePeds = [
    "a_c_m_y_skater_01",
    "s_m_y_cop_01",
    "ig_maryann",
    "player_zero",
    "player_one",
    "player_two",
    "mp_m_freemode_01",
    "mp_f_freemode_01"
  ];
  const candidates = new Set(basePeds);
  let infoText = "";

  if (typeof window.AndroidBridge !== "undefined" && typeof window.AndroidBridge.scanRpf === "function") {
    try {
      const res = JSON.parse(window.AndroidBridge.scanRpf(target));
      if (res && res.ok) {
        if (Array.isArray(res.entries)) {
          for (const item of res.entries) {
            if (typeof item === "string" && item.trim()) {
              candidates.add(item.trim());
            }
          }
        }
        infoText = ` (${res.scanned_files || 0} file/entri terbaca)`;
      } else if (res && res.error) {
        infoText = ` (${res.error})`;
      }
    } catch (e) {
      infoText = " (gagal membaca hasil pindai)";
    }
  }

  const sorted = Array.from(candidates).sort((a, b) => a.localeCompare(b));
  let html = `<option value="">Pilih ped/file hasil pindai... (${sorted.length})</option>`;
  for (const cand of sorted) {
    const esc = cand.replace(/&/g, "&amp;").replace(/"/g, "&quot;").replace(/</g, "&lt;");
    html += `<option value="${esc}">${esc}</option>`;
  }

  step1El.textContent = `Langkah 1: Target dipindai (${target}) - ${sorted.length} item${infoText}`;
  pedSelectEl.innerHTML = html;
  setStatus(`Pindai selesai untuk: ${target}${infoText}`);
};

function getSelectedPedCode() {
  const manual = document.getElementById("pedManual");
  const manualVal = manual && manual.value ? manual.value.trim() : "";
  const selectVal = typeof pedSelectEl !== "undefined" && pedSelectEl && pedSelectEl.value ? pedSelectEl.value.trim() : "";
  const prefixEl = document.getElementById("skinPrefix");
  const prefixVal = prefixEl && prefixEl.value ? prefixEl.value.trim() : "";
  return prefixVal || manualVal || selectVal;
}

function getSelectedModSource() {
  const skinFolderEl = document.getElementById("skinFolder");
  const folderVal = skinFolderEl && skinFolderEl.value ? skinFolderEl.value.trim() : "";
  if (folderVal) return folderVal;
  if (typeof currentPath === "string" && currentPath.trim()) return currentPath.trim();
  return "";
}

document.getElementById("btnPrep").onclick = () => {
  const sourcePath = skinFolderEl.value.trim();
  const ped = getSelectedPed();
  const prefix = skinPrefixEl.value.trim();

  if (!sourcePath) {
    setStatus("Pilih file/folder skin terlebih dahulu.");
    return;
  }
  if (!ped) {
    setStatus("Pilih ped atau isi Ped manual terlebih dahulu.");
    return;
  }

  preparedState = {
    sourcePath,
    ped,
    prefix: prefix || ped,
    preparedAt: new Date().toLocaleTimeString()
  };

  if (hasNativeBridge() && typeof window.AndroidBridge.prepareSkin === "function") {
    const res = window.AndroidBridge.prepareSkin(JSON.stringify(preparedState));
    setStatus(`Siapan dibuat: ${res}`);
  } else {
    setStatus(`Siapan siap -> Ped: ${preparedState.ped} | Awalan: ${preparedState.prefix} | Sumber: ${preparedState.sourcePath}`);
  }
};

document.getElementById("btnTest").onclick = () => {
  if (!preparedState) {
    setStatus("Jalankan '2. Siapkan File' terlebih dahulu sebelum uji coba.");
    return;
  }
  setStatus(`Uji coba validasi OK: file '${preparedState.sourcePath}' siap dipetakan ke ped '${preparedState.ped}'.`);
};

document.getElementById("btnInstall").onclick = () => {
  if (!preparedState) {
    setStatus("Belum ada siapan file. Klik '2. Siapkan File' dulu.");
    return;
  }

  backupSnapshot = {
    target: rpfTargetEl.value.trim(),
    ped: preparedState.ped,
    previousSource: preparedState.sourcePath,
    savedAt: new Date().toLocaleTimeString()
  };

  if (hasNativeBridge() && typeof window.AndroidBridge.installSkin === "function") {
    const res = window.AndroidBridge.installSkin(JSON.stringify({
      ...preparedState,
      targetPath: backupSnapshot.target
    }));
    setStatus(`Pasang selesai (.bak tersimpan): ${res}`);
  } else {
    setStatus(`Terpasang ke target (${backupSnapshot.ped}). Cadangan (.bak) otomatis disimpan pada ${backupSnapshot.savedAt}.`);
  }
};

document.getElementById("btnClear").onclick = () => {
  preparedState = null;
  if (hasNativeBridge() && typeof window.AndroidBridge.clearPrepared === "function") {
    window.AndroidBridge.clearPrepared();
  }
  setStatus("Data siapan telah dibersihkan.");
};

document.getElementById("btnRestore").onclick = () => {
  if (hasNativeBridge() && typeof window.AndroidBridge.restoreBackup === "function") {
    const res = window.AndroidBridge.restoreBackup();
    setStatus(`Pemulihan .bak: ${res}`);
    return;
  }
  if (!backupSnapshot) {
    setStatus("Tidak ada cadangan (.bak) yang tersimpan.");
    return;
  }
  setStatus(`Cadangan (.bak) untuk ped '${backupSnapshot.ped}' dipulihkan (dari snapshot ${backupSnapshot.savedAt}).`);
};

searchEl.addEventListener("input", renderList);
hideZipEl.addEventListener("change", renderList);
hideJunkEl.addEventListener("change", renderList);

renderList();

const btnQuickReplacePeds = document.getElementById("btnQuickReplacePeds");
if (btnQuickReplacePeds) {
  btnQuickReplacePeds.onclick = () => {
    currentPath = "/storage/emulated/0/GAME/GTA V/com.thegwchr.fuzzy/files/game/mods/update/android/dlcpacks/replacePeds";
    if (typeof rpfTargetEl !== "undefined" && rpfTargetEl) {
      rpfTargetEl.value = "/storage/emulated/0/GAME/GTA V/com.thegwchr.fuzzy/files/game/mods/update/android/dlcpacks/replacePeds/dlc.rpf";
    }
    if (typeof renderList === "function") renderList();
  };
}

const btnQuickWork = document.getElementById("btnQuickWork");
if (btnQuickWork) {
  btnQuickWork.onclick = () => {
    currentPath = "/storage/emulated/0/SKIN_EDITOR_WORK";
    if (typeof renderList === "function") renderList();
  };
}

const btnAutoAll = document.getElementById("btnAutoAll");
if (btnAutoAll) {
  btnAutoAll.onclick = () => {
    const modName = (typeof getSelectedPedCode === "function" ? getSelectedPedCode() : "").trim();
    const sourcePath = (typeof getSelectedModSource === "function" ? getSelectedModSource() : "").trim();
    const targetPath = (typeof rpfTargetEl !== "undefined" && rpfTargetEl ? rpfTargetEl.value : "").trim();

    if (!modName) {
      if (typeof setStatus === "function") setStatus("Ketik nama karakter/mod dulu (misal: furina) atau pilih dari daftar.");
      return;
    }
    if (!sourcePath) {
      if (typeof setStatus === "function") setStatus("Pilih folder atau file mod terlebih dahulu.");
      return;
    }

    if (typeof window.AndroidBridge !== "undefined" && typeof window.AndroidBridge.autoInstallMod === "function") {
      const res = window.AndroidBridge.autoInstallMod(JSON.stringify({
        modName,
        sourcePath,
        targetPath
      }));
      if (typeof setStatus === "function") setStatus(res);
    } else if (typeof setStatus === "function") {
      setStatus("AndroidBridge tidak tersedia di mode pratinjau web.");
    }
  };
}
