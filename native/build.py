"""Compile the JNI core using rustc and the bundled LLD, without an external C runtime."""
import pathlib,subprocess,sys,os
P=pathlib.Path
here=P(__file__).resolve().parent
targets={'arm64-v8a':'aarch64-linux-android','armeabi-v7a':'armv7-linux-androideabi',
         'x86':'i686-linux-android','x86_64':'x86_64-linux-android'}
rustc=os.environ.get('RUSTC','rustc')
host=next(l.split(': ')[1] for l in subprocess.check_output([rustc,'-vV'],text=True).splitlines() if l.startswith('host:'))
root=P(subprocess.check_output([rustc,'--print','sysroot'],text=True).strip())
lld=root/'lib/rustlib'/host/'bin'/('rust-lld.exe' if os.name=='nt' else 'rust-lld')
def build(abi,target):
    win=abi=='windows'
    out=here/'build'/abi
    out.mkdir(parents=True,exist_ok=True)
    obj=out/'core.o'
    subprocess.run([rustc,str(here/'core.rs'),'--edition=2021','--crate-type=lib','--emit=obj',
        '--target',target,'-Cpanic=abort','-Copt-level=3','-Crelocation-model=pic','-o',str(obj)],check=True)
    if win:
        exports=['arrow','swipe','delta','map','subnet','power','chunk','pace']
        args=['-flavor','link','/dll','/noentry','/nodefaultlib','/out:'+str(out/'drremote.dll'),
              *['/export:Java_net_darremote_RustCore_'+x for x in exports]]
    else:
        args=['-flavor','gnu','-shared','-z','defs','-z','noexecstack','-z','relro','-z','now',
              '-z','max-page-size=16384','-soname','libdrremote.so','-o',str(out/'libdrremote.so')]
    builtins=next((root/'lib/rustlib'/target/'lib').glob('libcompiler_builtins-*.rlib'))
    subprocess.run([str(lld),*args,str(obj),str(builtins)],check=True)
if __name__=='__main__':
    if 'windows' in sys.argv:build('windows','x86_64-pc-windows-msvc')
    if 'android' in sys.argv:
        for abi,target in targets.items():build(abi,target)
