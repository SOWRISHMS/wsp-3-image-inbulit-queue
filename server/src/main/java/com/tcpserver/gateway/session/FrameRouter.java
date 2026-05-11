package com.websocket.gateway.session;

import org.springframework.stereotype.Component;

import com.websocket.gateway.handler.WsClientHandler;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

@Component
public class FrameRouter {
    private final BinaryFrameHandler binary; private final TextFrameHandler text;
    public FrameRouter(BinaryFrameHandler binary, TextFrameHandler text){ this.binary=binary; this.text=text; }
    public void route(ByteBuffer buf, WsClientHandler h){
        byte t=buf.get();
        if(t==0x01){ int len=buf.getInt(); byte[] b=new byte[len]; buf.get(b); text.handle(new String(b, StandardCharsets.UTF_8), h);} else if(t==0x02){ binary.handle(buf,h);} }
}
