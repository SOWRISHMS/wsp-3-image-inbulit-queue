package com.websocket.common.util;

/**
 * Utility for detecting image formats from binary headers.
 */
public class ImageFormatUtils {

    public static String getExtension(byte[] data) {
        if (data == null || data.length < 4) return "jpg";
        
        // JPEG: FF D8 FF
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) return "jpg";
        
        // PNG: 89 50 4E 47
        if ((data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G') return "png";
        
        // BMP: 42 4D
        if (data[0] == 'B' && data[1] == 'M') return "bmp";
        
        // GIF: 47 49 46
        if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F') return "gif";
        
        return "jpg"; // Default
    }
}
