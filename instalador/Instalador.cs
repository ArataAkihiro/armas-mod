// Instalador y actualizador. Se compila con el csc.exe incluido en Windows (C# 5).
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Net;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

static class Program {
	const string Manifest = "@MANIFEST@";
	static readonly JavaScriptSerializer Json = new JavaScriptSerializer { MaxJsonLength = int.MaxValue };
	static string manifest = Manifest, mc, dir;
	static bool update, silent, test;
	static int pid;

	[STAThread]
	static int Main(string[] a) {
		string app = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
		mc = Path.Combine(app, ".minecraft"); dir = Path.Combine(app, ".armas");
		for (int i = 0; i < a.Length; i++) {
			if (a[i] == "--update") update = true;
			else if (a[i] == "--silent") silent = true;
			else if (a[i] == "--pid") int.TryParse(a[++i], out pid);
			else if (a[i] == "--manifest") { manifest = a[++i]; test = true; }
			else if (a[i] == "--mc") mc = a[++i];
			else if (a[i] == "--dir") dir = a[++i];
		}
		ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072; // TLS 1.2
		if (silent) {
			try { Run(delegate(string s, int p) { Console.WriteLine(p + "% " + s); }); return 0; }
			catch (Exception e) { Console.Error.WriteLine("ERROR: " + e.Message); return 1; }
		}
		Application.EnableVisualStyles();
		Application.Run(Window());
		return 0;
	}

	static Form Window() {
		var f = new Form { Text = "Armas", ClientSize = new Size(440, 210), FormBorderStyle = FormBorderStyle.FixedSingle, MaximizeBox = false,
			StartPosition = FormStartPosition.CenterScreen, BackColor = Color.FromArgb(16, 18, 22), ForeColor = Color.White, Font = new Font("Segoe UI", 10) };
		var t = new Label { Text = "ARMAS", Font = new Font("Segoe UI", 26, FontStyle.Bold), ForeColor = Color.FromArgb(242, 169, 59), Location = new Point(20, 12), AutoSize = true };
		var l = new Label { Text = "Instala el juego en un perfil aparte. No toca tus otros mods ni mundos.\nCierra antes el launcher de Minecraft.", Location = new Point(24, 68), Size = new Size(395, 48) };
		var bar = new ProgressBar { Location = new Point(24, 122), Size = new Size(392, 16) };
		var b = new Button { Text = update ? "Actualizando..." : "Instalar", Location = new Point(24, 152), Size = new Size(392, 38), FlatStyle = FlatStyle.Flat, BackColor = Color.FromArgb(242, 169, 59), ForeColor = Color.Black };
		bool done = false;
		EventHandler go = delegate {
			if (done) { f.Close(); return; }
			b.Enabled = false;
			new Thread(delegate() {
				string end; bool ok = false;
				try { Run(delegate(string s, int p) { f.Invoke((Action)delegate { l.Text = s; bar.Value = Math.Min(100, p); }); });
					end = "Listo. Abre el launcher de Minecraft, elige el perfil \"Armas\" y pulsa Jugar."; ok = true; }
				catch (Exception e) { end = "No se pudo completar: " + e.Message; }
				f.Invoke((Action)delegate { l.Text = end; done = ok; b.Text = ok ? "Cerrar" : "Reintentar"; b.Enabled = true; });
			}) { IsBackground = true }.Start();
		};
		b.Click += go;
		if (update) f.Shown += go;
		f.Controls.AddRange(new Control[] { t, l, bar, b });
		return f;
	}

	static void Run(Action<string, int> say) {
		if (pid > 0) { say("Esperando a que se cierre Minecraft...", 0); try { Process.GetProcessById(pid).WaitForExit(60000); } catch (ArgumentException) { } }
		say("Buscando la última versión...", 2);
		var m = Obj(Encoding.UTF8.GetString(Get(test ? manifest : manifest + "?t=" + DateTime.UtcNow.Ticks))) /* GitHub cachea "latest" */;
		string game = (string)m["minecraft"], loader = (string)m["loader"], version = "fabric-loader-" + loader + "-" + game;
		if (!Directory.Exists(mc)) throw new Exception("no encuentro Minecraft. Abre el launcher oficial una vez y vuelve a probar.");

		// 1. Descargar y verificar todo en una carpeta temporal antes de tocar nada
		var files = new List<Dictionary<string, object>>();
		foreach (object o in (System.Collections.IEnumerable)m["files"]) files.Add((Dictionary<string, object>)o);
		string staging = Path.Combine(dir, ".descarga");
		if (Directory.Exists(staging)) Directory.Delete(staging, true);
		var keep = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
		var fresh = new List<string>();
		for (int i = 0; i < files.Count; i++) {
			string path = (string)files[i]["path"], sha = (string)files[i]["sha512"], target = Safe(dir, path);
			say("Descargando " + Path.GetFileName(path), 5 + 80 * i / files.Count);
			keep.Add(path);
			if (File.Exists(target) && Sha(File.ReadAllBytes(target)) == sha) continue;
			byte[] data = Get((string)files[i]["url"]);
			if (Sha(data) != sha) throw new Exception("la descarga de " + Path.GetFileName(path) + " está dañada.");
			string tmp = Safe(staging, path);
			Directory.CreateDirectory(Path.GetDirectoryName(tmp));
			File.WriteAllBytes(tmp, data);
			fresh.Add(path);
		}
		byte[] profile = Get("https://meta.fabricmc.net/v2/versions/loader/" + game + "/" + loader + "/profile/json");

		// 2. Aplicar. Solo se borra lo que instaló una versión anterior de este instalador
		say("Instalando...", 88);
		Directory.CreateDirectory(dir);
		string record = Path.Combine(dir, "instalado.json");
		if (File.Exists(record)) foreach (object o in (System.Collections.IEnumerable)Obj(File.ReadAllText(record))["files"]) {
			string old = (string)o;
			if (!keep.Contains(old) && File.Exists(Safe(dir, old))) File.Delete(Safe(dir, old));
		}
		foreach (string path in fresh) {
			string target = Safe(dir, path);
			Directory.CreateDirectory(Path.GetDirectoryName(target));
			File.Copy(Safe(staging, path), target, true);
		}
		if (Directory.Exists(staging)) Directory.Delete(staging, true);
		File.WriteAllText(record, Json.Serialize(new Dictionary<string, object> { { "version", m["version"] }, { "files", new List<string>(keep) } }));
		string self = Assembly.GetExecutingAssembly().Location, copy = Path.Combine(dir, "ArmasInstalador.exe");
		if (!string.Equals(self, copy, StringComparison.OrdinalIgnoreCase)) File.Copy(self, copy, true);
		string options = Path.Combine(dir, "options.txt"), mine = Path.Combine(mc, "options.txt");
		if (!File.Exists(options) && File.Exists(mine)) File.Copy(mine, options); // conserva tus controles y sensibilidad

		// 3. Fabric y perfil del launcher
		say("Creando el perfil...", 94);
		string vdir = Path.Combine(mc, "versions", version);
		Directory.CreateDirectory(vdir);
		File.WriteAllBytes(Path.Combine(vdir, version + ".json"), profile);
		int found = 0;
		foreach (string name in new[] { "launcher_profiles.json", "launcher_profiles_microsoft_store.json" }) {
			string p = Path.Combine(mc, name);
			if (!File.Exists(p)) continue;
			found++;
			var root = Obj(File.ReadAllText(p));
			if (!root.ContainsKey("profiles")) root["profiles"] = new Dictionary<string, object>();
			var all = (Dictionary<string, object>)root["profiles"];
			if (!all.ContainsKey("armas")) File.Copy(p, p + ".antes-de-armas", true);
			string now = DateTime.UtcNow.ToString("yyyy-MM-ddTHH:mm:ss.fffZ");
			var e = all.ContainsKey("armas") ? (Dictionary<string, object>)all["armas"] : new Dictionary<string, object> { { "created", now }, { "javaArgs", "-Xmx4G -XX:+UseZGC" } };
			e["name"] = "Armas"; e["type"] = "custom"; e["icon"] = "TNT"; e["lastVersionId"] = version; e["gameDir"] = dir; e["lastUsed"] = now;
			all["armas"] = e;
			File.WriteAllText(p + ".tmp", Json.Serialize(root), new UTF8Encoding(false));
			File.Replace(p + ".tmp", p, null);
		}
		if (found == 0) throw new Exception("abre el launcher oficial de Minecraft una vez y vuelve a probar.");
		say("Listo: Armas " + m["version"], 100);
	}

	static Dictionary<string, object> Obj(string s) { return (Dictionary<string, object>)Json.DeserializeObject(s.TrimStart('\uFEFF')); }

	static string Safe(string root, string rel) {
		string full = Path.GetFullPath(Path.Combine(root, rel)), r = Path.GetFullPath(root).TrimEnd('\\') + "\\";
		if (!full.StartsWith(r, StringComparison.OrdinalIgnoreCase)) throw new Exception("ruta no válida: " + rel);
		return full;
	}

	static byte[] Get(string url) {
		if (!url.StartsWith("https://")) { if (test) return File.ReadAllBytes(url); throw new Exception("dirección no segura"); }
		for (int i = 0; ; i++) try {
			using (var w = new WebClient()) { w.Headers["User-Agent"] = "armas-instalador"; return w.DownloadData(url); }
		} catch (WebException) { if (i == 2) throw; Thread.Sleep(1000); }
	}

	static string Sha(byte[] d) { using (var s = SHA512.Create()) return BitConverter.ToString(s.ComputeHash(d)).Replace("-", "").ToLowerInvariant(); }
}
