package com.pantheon.personal;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** A bounded UTF-8 read that closes its input even on an error. */
final class BoundedResponse {
    static String readText(InputStream stream,int maxBytes,String emptyError,String sizeError)throws IOException {
        if(stream==null)throw new IOException(emptyError);
        try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[8192];
            int count;
            while((count=in.read(buffer))!=-1) {
                if(out.size()+count>maxBytes)throw new IOException(sizeError);
                out.write(buffer,0,count);
            }
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }
    }
}
