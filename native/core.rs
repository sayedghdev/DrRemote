// SPDX-License-Identifier: GPL-3.0-only
// Primitive JNI arguments only. No pointers are dereferenced or retained.
#![no_std]
#![forbid(unsafe_op_in_unsafe_fn)]
#![allow(non_snake_case)]
#[panic_handler]
fn panic(_: &core::panic::PanicInfo) -> ! { loop { core::hint::spin_loop() } }

fn direction(x: f32, y: f32) -> i32 {
    if !x.is_finite() || !y.is_finite() || (x == 0. && y == 0.) { return 0 }
    if x.abs() > y.abs() { if x > 0. {4} else {3} }
    else if y > 0. {2} else {1}
}

#[no_mangle]
pub extern "system" fn Java_net_darremote_RustCore_arrow(_:usize,_:usize,x:f32,y:f32,r:f32,center:f32)->i32 {
    let distance = x*x + y*y;
    if !distance.is_finite() || distance > r*r {0}
    else if distance <= center*center {5}
    else {direction(x,y)}
}

// High word carries signed travel consumed. Low word carries steps and key.
#[no_mangle]
pub extern "system" fn Java_net_darremote_RustCore_swipe(_:usize,_:usize,x:f32,y:f32,speed:i32,last:i32)->i64 {
    let key = direction(x,y);
    if key == 0 {return 0}
    let stride = if speed <= 0 {62} else if speed == 1 {40} else {28};
    let threshold = if last == 0 {10} else if key != last {16} else {stride};
    let d = if key >= 3 {x} else {y};
    let travel = d.abs() as i32;
    if travel < threshold {return 0}
    let repeat = ((travel-threshold)/stride).min(4);
    let used = (threshold + repeat*stride) * if d < 0. {-1} else {1};
    ((used as i64)<<32) | (((repeat+1)*10 + key) as i64)
}

#[no_mangle]
pub extern "system" fn Java_net_darremote_RustCore_delta(_:usize,_:usize,pixels:f32,dimension:i32,speed:i32)->i32 {
    let gain = match speed {0=>11000.,1=>15500.,_=>20500.};
    let v = pixels*gain / dimension.max(1) as f32;
    let n = (v as i32).clamp(-10000,10000);
    let f = v-n as f32;
    (n + if f>=0.5 {1} else if f< -0.5 {-1} else {0}).clamp(-10000,10000)
}

// Screen-space hit testing after zoom and pan. -1 means outside the image.
#[no_mangle]
pub extern "system" fn Java_net_darremote_RustCore_map(_:usize,_:usize,x:f32,y:f32,w:f32,h:f32)->i64 {
    if !(w>0. && h>0. && x>=0. && y>=0. && x<=w && y<=h) {return -1}
    (((x/w).to_bits() as i64)<<32) | (y/h).to_bits() as i64
}

#[no_mangle]
pub extern "system" fn Java_net_darremote_RustCore_subnet(_:usize,_:usize,a:i32,b:i32,prefix:i32)->i32 {
    ((1..=30).contains(&prefix) && ((a^b) as u32 >> (32-prefix)) == 0) as i32
}

#[no_mangle]
pub extern "system" fn Java_net_darremote_RustCore_power(_:usize,_:usize,state:i32,configured:i32)->i32 {
    match state {1 | -1=>1, 2 | 0 if configured!=0=>2, _=>0}
}

// Reject negative offsets, oversized chunks, overflow and writes beyond the declared file.
#[no_mangle]
pub extern "system" fn Java_net_darremote_RustCore_chunk(_:usize,_:usize,pos:i64,size:i64,n:i32)->i32 {
    (pos>=0 && (0..=131072).contains(&n) &&
     pos.checked_add(n as i64).is_some_and(|end|size<0 || end<=size)) as i32
}

#[no_mangle]
pub extern "system" fn Java_net_darremote_RustCore_pace(_:usize,_:usize,rate:i32,delay:i32,stable:i32,loss:i32)->i64 {
    let rate=rate.clamp(900,6000);
    let delay=delay.clamp(0,120);
    let (rate,delay,count)=if loss!=0 {
        ((rate*2/3).max(900),(delay+24).min(120),0)
    } else if stable>=49 {
        ((rate+300).min(6000),(delay-6).max(0),0)
    } else {(rate,delay,stable.max(0)+1)};
    ((rate as i64)<<32) | ((delay as i64)<<16) | count as i64
}

#[cfg(windows)]
#[no_mangle]
pub static _fltused: i32 = 0;
