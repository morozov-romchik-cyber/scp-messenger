using System;
using System.IO;
using System.Reflection;
using System.Windows.Forms;
using System.Diagnostics;
using System.Text.RegularExpressions;
using System.Collections.Generic;
using Microsoft.Win32;
using System.Security.Cryptography;
using System.Drawing;
using System.Threading;

[assembly: AssemblyTitle("SCP Messenger")]
[assembly: AssemblyVersion("1.0.1.2")]
class Launcher {
 const string Title="SCP Messenger", Package="com.scp.messenger";
 static string root=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"SCP Messenger Windows");
 static string apk=Path.Combine(root,"SCP-Messenger-1.0.1.2.apk");
 static string config=Path.Combine(root,"instance.txt");
 static string player;
 static string Key(string name) {
  return Registry.GetValue(@"HKEY_LOCAL_MACHINE\SOFTWARE\BlueStacks_nxt",name,null) as string;
 }
 static string Hash(Stream s) {
  using(var sha=SHA256.Create())return BitConverter.ToString(sha.ComputeHash(s)).Replace("-","");
 }
 static void Extract(){
  Directory.CreateDirectory(root);
  using(var src=Assembly.GetExecutingAssembly().GetManifestResourceStream("original.apk")){
   string digest=Hash(src);
   if(File.Exists(apk))using(var old=File.OpenRead(apk))if(Hash(old)==digest)return;
   src.Position=0;
   string tmp=Path.Combine(root,Path.GetRandomFileName());
   try{
    using(var dst=File.Open(tmp,FileMode.CreateNew,FileAccess.Write))src.CopyTo(dst);
    using(var copy=File.OpenRead(tmp))if(Hash(copy)!=digest)throw new IOException("Ошибка проверки APK");
    if(File.Exists(apk))File.Replace(tmp,apk,null);else File.Move(tmp,apk);
   }finally{File.Delete(tmp);}
  }
 }
 static bool Valid(string id){return Regex.IsMatch(id,@"\A[A-Za-z][A-Za-z0-9_]{1,50}\z") && !id.StartsWith("Nougat",StringComparison.OrdinalIgnoreCase);}
 static List<string> Instances(string file){
  var list=new List<string>();
  if(File.Exists(file))foreach(string line in File.ReadLines(file)){
   Match m=Regex.Match(line,@"^bst\.instance\.([A-Za-z0-9_]+)\.display_name=");
   if(m.Success && Valid(m.Groups[1].Value) && !list.Contains(m.Groups[1].Value))list.Add(m.Groups[1].Value);
  }
  return list;
 }
 static string Command(string id,bool install){
  if(!Valid(id))throw new Exception("Выберите Android 9 или новее.");
  return "--instance "+id+(install?" --cmd installApk --filepath \""+apk+"\" --source \"bsx_local_apk\" --bridge":" --cmd launchApp --package "+Package);
 }
 static void Run(string id,bool install){
  Process.Start(new ProcessStartInfo(player,Command(id,install)){UseShellExecute=false,WorkingDirectory=Path.GetDirectoryName(player)});
 }
 static void Open(string target){Process.Start(new ProcessStartInfo(target){UseShellExecute=true});}
 static Button Btn(Form f,string text,int x,int y,int w,Action action){
  var b=new Button{Text=text,Left=x,Top=y,Width=w,Height=42,FlatStyle=FlatStyle.Flat,BackColor=Color.FromArgb(37,47,58)};
  b.Click+=delegate{try{action();}catch(Exception e){MessageBox.Show(e.Message,Title);}};
  f.Controls.Add(b);return b;
 }
 static void Setup(){
  var f=new Form{Text=Title,ClientSize=new Size(510,348),StartPosition=FormStartPosition.CenterScreen,FormBorderStyle=FormBorderStyle.FixedDialog,MaximizeBox=false,BackColor=Color.FromArgb(14,18,23),ForeColor=Color.White,Font=new Font("Segoe UI",10)};
  f.Icon=Icon.ExtractAssociatedIcon(Application.ExecutablePath);
  f.Controls.Add(new Label{Text="SCP   /   MESSENGER     ·     1.0.1.2",Left=24,Top=22,Width=465,Height=32,ForeColor=Color.Aquamarine,Font=new Font("Consolas",15,FontStyle.Bold)});
  var msg=new Label{Left=24,Top=65,Width=462,Height=82};
  f.Controls.Add(msg);
  var box=new ComboBox{Left=24,Top=158,Width=462,DropDownStyle=ComboBoxStyle.DropDownList};
  f.Controls.Add(box);
  var install=Btn(f,"1. Установить APK",24,210,220,delegate{
   Run(box.Text,true);msg.Text="Дождитесь появления значка SCP Messenger в BlueStacks. Затем нажмите «Открыть». Если установка не началась, перетащите APK из папки в окно BlueStacks.";
  });
  var launch=Btn(f,"2. Открыть",259,210,227,delegate{
   Run(box.Text,false);File.WriteAllText(config,box.Text);f.Close();
  });
  launch.BackColor=Color.FromArgb(25,102,88);
  Action refresh=delegate{
   player=Path.Combine(Key("InstallDir")??Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),"BlueStacks_nxt"),"HD-Player.exe");
   var ids=Instances(Path.Combine(Key("DataDir")??Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.CommonApplicationData),"BlueStacks_nxt"),"bluestacks.conf"));
   box.Items.Clear();box.Items.AddRange(ids.ToArray());
   if(ids.Count>0)box.SelectedIndex=0;
   if(File.Exists(config)&&ids.Contains(File.ReadAllText(config)))box.SelectedItem=File.ReadAllText(config);
   install.Enabled=launch.Enabled=box.Enabled=File.Exists(player)&&ids.Count>0;
   msg.Text=!File.Exists(player)?"Для запуска нужен BlueStacks 5. После установки откройте его один раз и нажмите «Обновить».":ids.Count==0?"Создайте в BlueStacks окно Android 9 или новее и нажмите «Обновить». Можно также перетащить APK из папки в окно эмулятора.":"Выберите окно BlueStacks и установите приложение один раз. В дальнейшем EXE сразу откроет мессенджер. Для возврата к настройке удерживайте Shift при запуске.";
  };
  Btn(f,"BlueStacks 5 ↗",24,275,147,delegate{Open("https://www.bluestacks.com/ru/index.html");});
  Btn(f,"Обновить",182,275,142,refresh);
  Btn(f,"Папка APK",335,275,151,delegate{Open(root);});
  refresh();
  if(launch.Enabled && File.Exists(config) && box.Text==File.ReadAllText(config) && (Control.ModifierKeys & Keys.Shift)==0){Run(box.Text,false);return;}
  Application.Run(f);
 }
 [STAThread] static int Main(string[] args){
  try{
   if(args.Length==1 && args[0]=="--test"){
    root=Path.Combine(Path.GetTempPath(),Guid.NewGuid().ToString());apk=Path.Combine(root,"test.apk");
    try{
     Extract();Extract();
     using(var fs=File.OpenRead(apk))using(var src=File.OpenRead("original.apk"))if(Hash(fs)!=Hash(src))return 2;
     string file=Path.Combine(root,"test.conf");
     File.WriteAllText(file,"bst.instance.Nougat32.display_name=x\nbst.instance.Pie64_1.display_name=y\n");
     var ids=Instances(file);
     if(ids.Count!=1 || ids[0]!="Pie64_1" || !Command(ids[0],true).Contains(apk) || !Command(ids[0],false).EndsWith(Package))return 3;
     return 0;
    }finally{if(Directory.Exists(root))Directory.Delete(root,true);}
   }
   Application.EnableVisualStyles();
   using(var guard=new Mutex(false,"Local\\SCPMessengerAPK112")){
    if(!guard.WaitOne(0))return 0;
    Extract();Setup();
   }
   return 0;
  }catch(Exception e){if(args.Length==0)MessageBox.Show(e.Message,Title);return 1;}
 }
}
