using System;
using System.Diagnostics;
using System.IO;
using System.Windows.Forms;
[assembly:System.Reflection.AssemblyVersion("2.1.13.0")]
[assembly:System.Reflection.AssemblyProduct("Dr Remote")]
[assembly:System.Reflection.AssemblyCompany("Dr Sayed Ghanem")]
class Launcher {
 [STAThread] static int Main(string[] args){
  string root=AppDomain.CurrentDomain.BaseDirectory;
  try {
   var psi=new ProcessStartInfo(Path.Combine(root,@"runtime\bin\javaw.exe"),"-Dfile.encoding=UTF-8 -cp \"app/DrRemote.jar;app/gson.jar;app/zxing.jar\" net.darremote.mobile.Desk");
   psi.WorkingDirectory=root;
   psi.UseShellExecute=false;
   using(var proc=Process.Start(psi)){
    proc.WaitForExit();
    if(proc.ExitCode!=0)throw new Exception("Please extract the complete folder including app and runtime.");
   }
   return 0;
  } catch(Exception ex){MessageBox.Show(ex.Message,"Dr Remote");return 1;}
 }
}
