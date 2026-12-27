package com.ebay.cloud.reparo.api.data.converters;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.thoughtworks.xstream.io.json.*;
import org.apache.commons.lang.StringUtils;
import net.sf.json.JSONObject;
import java.io.Writer;

/**
 * Extend the standard JSONWriter to allow for setting a specific JSON value (setText()).
 */
public class EbayJsonWriter extends JsonWriter {

    /**
     * Create a JsonWriter where the writer mode can be chosen.
     * 
     * @param writer the {@link Writer} where the JSON is written to
     * @param mode the JsonWriter mode
     * @since 1.3.1
     * @see #JsonWriter(Writer, int, Format)
     */
    public EbayJsonWriter(Writer writer, int mode) {
        super(writer, mode, new Format());
    }

    /**
     * {@inheritDoc}
     */
    protected void addValue(String value, Type type) {
        if (!StringUtils.isEmpty(value) &&
            value.charAt(0) == '{' && value.charAt(value.length()-1) == '}') {
            JSONObject json = ConverterUtils.convertToJSONObject(value);
            if (json != null) {
                if (value.charAt(1) == '\'') {
                    this.writer.write(json.toString());
                } else {
                    this.writer.write(value);
                }
            } else {
                writer.write("\"\"");
            }
        } else {
            String v = value;
            if ((type == Type.STRING)  &&
                !StringUtils.isEmpty(value) &&
                value.charAt(0) == '"' && value.charAt(value.length()-1) == '"') {
                v = value.substring(1, value.length() - 1);
            }
            if (type == Type.STRING) {
                writer.write('"');
            }
            writeText(v);
            if (type == Type.STRING) {
                writer.write('"');
            }
        }
    }

    private void writeText(String text) {
        int length = text.length();
        for (int i = 0; i < length; i++ ) {
            char c = text.charAt(i);
            switch (c) {
            case '"':
                this.writer.write("\\\"");
                break;
            case '\\':
                this.writer.write("\\\\");
                break;
            // turn this off - it is no CTRL char anyway
            // case '/':
            // this.writer.write("\\/");
            // break;
            case '\b':
                this.writer.write("\\b");
                break;
            case '\f':
                this.writer.write("\\f");
                break;
            case '\n':
                this.writer.write("\\n");
                break;
            case '\r':
                this.writer.write("\\r");
                break;
            case '\t':
                this.writer.write("\\t");
                break;
            default:
                if (c > 0x1f) {
                    this.writer.write(c);
                } else {
                    this.writer.write("\\u");
                    String hex = "0000" + Integer.toHexString(c);
                    this.writer.write(hex.substring(hex.length() - 4));
                    
                }
            }
        }
    }
}
