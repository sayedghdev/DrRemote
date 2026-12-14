using System;
using System.IO;
using System.Threading;
using System.Runtime.InteropServices;
using System.Diagnostics;

[ComImport,Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class Enumerator {}
[ComImport,Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface Devices {
 void Skip();
 void GetDefaultAudioEndpoint(int flow,int role,out Device device);
}
[ComImport,Guid("D666063F-1587-4E43-81F1-B948E807363F"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface Device {
 void Activate(ref Guid guid,int context,IntPtr options,[MarshalAs(UnmanagedType.IUnknown)] out object obj);
}
[ComImport,Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface Client {
 void Initialize(int mode,uint flags,long duration,long period,IntPtr format,IntPtr session);
 void BufferSize(); void Latency(); void Padding(); void Supported();
 void GetMixFormat(out IntPtr fmt);
 void Period(); void Start(); void Stop(); void Reset(); void EventHandle();
 void GetService(ref Guid id,[MarshalAs(UnmanagedType.IUnknown)]out object service);
}
[ComImport,Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface Capture {
 void GetBuffer(out IntPtr p,out uint frames,out uint flags,IntPtr pos,IntPtr time);
 void ReleaseBuffer(uint frames);
 void GetNextPacketSize(out uint frames);
}
class Playback {
 int channels,rate,align,bits,kind;
 double left,right; int phase;
 byte[] data=new byte[0];
 Stream output;
 byte[] chunk=new byte[3840];
 int n;
 int sent;
 double Sample(int offset){
  if(kind==3)return BitConverter.ToSingle(data,offset);
  if(bits==16)return BitConverter.ToInt16(data,offset)/32768.0;
  if(bits==24)return ((data[offset]<<8)|(data[offset+1]<<16)|(data[offset+2]<<24))/2147483648.0;
  return BitConverter.ToInt32(data,offset)/2147483648.0;
 }
 void Write(double value){
  int s=(int)Math.Max(-32768,Math.Min(32767,value*32768));
  chunk[n++]=(byte)s;chunk[n++]=(byte)(s>>8);
  if(n==chunk.Length){output.Write(chunk,0,n);output.Flush();n=0;sent++;}
 }
 void Convert(int frames,bool silent){
  for(int i=0;i<frames;i++){
   int off=i*align;
   double l=silent?0:Sample(off),r=channels==1?l:silent?0:Sample(off+bits/8);
   if(channels>=3&&!silent){double center=.707*Sample(off+bits/4);l+=center;r+=center;}
   phase+=48000;
   while(phase>=rate){
    phase-=rate;
    double t=phase/48000.0;
    Write(l+(left-l)*t);Write(r+(right-r)*t);
   }
   left=l;right=r;
  }
 }
 void Run(bool check){
  Device device;
  ((Devices)new Enumerator()).GetDefaultAudioEndpoint(0,0,out device);
  object obj; Guid guid=typeof(Client).GUID;
  device.Activate(ref guid,23,IntPtr.Zero,out obj);
  Client client=(Client)obj;IntPtr fmt;client.GetMixFormat(out fmt);
  try{
   channels=Marshal.ReadInt16(fmt,2);rate=Marshal.ReadInt32(fmt,4);
   align=Marshal.ReadInt16(fmt,12);bits=Marshal.ReadInt16(fmt,14);
   kind=(ushort)Marshal.ReadInt16(fmt,0);if(kind==65534)kind=Marshal.ReadInt32(fmt,24);
   if(!((kind==3&&bits==32)||(kind==1&&(bits==16||bits==24||bits==32)))||rate<8000||rate>384000||channels<1||channels>32||align<channels*bits/8)throw new NotSupportedException();
   client.Initialize(0,0x20000,1000000,0,fmt,IntPtr.Zero);
  }finally{Marshal.FreeCoTaskMem(fmt);}
  guid=typeof(Capture).GUID;client.GetService(ref guid,out obj);
  Capture input=(Capture)obj;
  output=check?Stream.Null:Console.OpenStandardOutput();
  client.Start();
  try{
   if(!check){var watch=new Thread(()=>{Console.OpenStandardInput().ReadByte();Environment.Exit(0);});watch.IsBackground=true;watch.Start();output.WriteByte(1);output.Flush();}
   Stopwatch timer=Stopwatch.StartNew();
   while(!check||timer.ElapsedMilliseconds<350){
    uint count,flags;
    input.GetNextPacketSize(out count);
    if(count==0){Thread.Sleep(4);continue;}
    IntPtr p;input.GetBuffer(out p,out count,out flags,IntPtr.Zero,IntPtr.Zero);
    bool silent=(flags&2)!=0;
    try{
     int size=checked((int)count*align);
     if(!silent){if(data.Length<size)data=new byte[size];Marshal.Copy(p,data,0,size);}
    }finally{input.ReleaseBuffer(count);}
    Convert((int)count,silent);
   }
   if(check)Console.WriteLine("WASAPI loopback ready: "+rate+" Hz, channels "+channels+", packets "+sent);
  }finally{client.Stop();}
 }
 [MTAThread] static int Main(string[] args){
  try{
   if(args.Length==1&&args[0]=="--test"){
    foreach(int hz in new int[]{44100,48000,96000}){
     Playback a=new Playback();a.channels=2;a.align=8;a.rate=hz;a.kind=3;a.bits=32;
     MemoryStream result=new MemoryStream();a.output=result;a.data=new byte[hz*8];
     for(int i=0;i<hz;i++){Buffer.BlockCopy(BitConverter.GetBytes(.5f),0,a.data,8*i,4);Buffer.BlockCopy(BitConverter.GetBytes(-.5f),0,a.data,8*i+4,4);}
     a.Convert(hz,false);byte[] b=result.ToArray();
     if(b.Length!=192000||BitConverter.ToInt16(b,800)!=16384||BitConverter.ToInt16(b,802)!=-16384)throw new Exception();
    }
    Console.WriteLine("PASS PCM stereo 44.1 / 48 / 96 kHz");return 0;
   }
   if(args.Length!=1||(args[0]!="--check"&&args[0]!="--stream"))return 2;
   new Playback().Run(args[0]=="--check");return 0;
  }catch(Exception e){Console.Error.WriteLine(e.GetType().Name+" "+e.HResult.ToString("X8"));return 1;}
 }
}
