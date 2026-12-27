/*
 * CL_SUN_COPYRIGHT_JVM_BEGIN
 *   If you or the company you represent has a separate agreement with both
 *   CableLabs and Sun concerning the use of this code, your rights and
 *   obligations with respect to this code shall be as set forth therein. No
 *   license is granted hereunder for any other purpose.
 * CL_SUN_COPYRIGHT_JVM_END
*/

/*
 * @(#)PropertyExpander.java	1.3 06/10/10
 *
 * Copyright  1990-2006 Sun Microsystems, Inc. All Rights Reserved.  
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER  
 *   
 * This program is free software; you can redistribute it and/or  
 * modify it under the terms of the GNU General Public License version  
 * 2 only, as published by the Free Software Foundation.   
 *   
 * This program is distributed in the hope that it will be useful, but  
 * WITHOUT ANY WARRANTY; without even the implied warranty of  
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU  
 * General Public License version 2 for more details (a copy is  
 * included at /legal/license.txt).   
 *   
 * You should have received a copy of the GNU General Public License  
 * version 2 along with this work; if not, write to the Free Software  
 * Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA  
 * 02110-1301 USA   
 *   
 * Please contact Sun Microsystems, Inc., 4150 Network Circle, Santa  
 * Clara, CA 95054 or visit www.sun.com if you need additional  
 * information or have any questions. 
 *
 */

package com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.LoadUtil;

// Note that there are two versions of this class, a subsetted
// version for CDC (which does not support the java.net.URI class)
// and this version in FP. Be sure you're editting the right one!
import java.security.GeneralSecurityException;

import java.io.*;
import java.util.Map;

/**
 * A utility class to expand properties embedded in a string.
 * Strings of the form ${some.property.name} are expanded to
 * be the value of the property. Also, the special ${/} property
 * is expanded to be the same as file.separator. If a property
 * is not set, a GeneralSecurityException will be thrown.
 *
 * @version 1.4
 * @author Roland Schemers
 */
public class PropertyExpander {

    public static class ExpandException extends GeneralSecurityException {
	    /**
		 * 
		 */
		private static final long serialVersionUID = 7738038730753628088L;

		public ExpandException(String msg) {
	        super(msg);
	    }
    }

    public static String expand(String value, Map<String,String> properties) 
        throws ExpandException {

	    if (value == null)
	        return null;

	    int p = value.indexOf("${", 0);

	    // no special characters
	    if (p == -1) return value;

	    StringBuffer sb = new StringBuffer(value.length());
	    int max = value.length();
	    int i = 0;  // index of last character we copied

        scanner:
	    while (p < max) {
	        if (p > i) {
		        // copy in anything before the special stuff
		        sb.append(value.substring(i, p));
		        i = p;
	        }
	        int pe = p+2;

	        // do not expand ${{ ... }}
	        if (pe < max && value.charAt(pe) == '{') {
		        pe = value.indexOf("}}", pe);
		        if (pe == -1 || pe+2 == max) {
		            // append remaining chars
		            sb.append(value.substring(p));
		            break scanner;
		        } else {
		            // append as normal text
		            pe++;
		            sb.append(value.substring(p, pe+1));
		        }
            } else {
		    while ((pe < max) && (value.charAt(pe) != '}')) {
		        pe++;
		    }
		    if (pe == max) {
		        // no matching '}' found, just add in as normal text
		        sb.append(value.substring(p, pe));
		        break scanner;
		    }
		    String prop = value.substring(p+2, pe);
		    if (prop.equals("/")) {
		        sb.append(java.io.File.separatorChar);
		    } else {
		        String val = properties.get(prop);
		        if (val != null) {
			        sb.append(val);
		        } else {
                    // Allow shell script gunk
                    if (prop.indexOf('%') > 0 || prop.indexOf('#') > 0) {
                        sb.append("${").append(prop).append("}");
                    } else {
			            throw new ExpandException("unable to expand property " + prop);
                    }
		        }
		    }
	    }
	    i = pe+1;
	    p = value.indexOf("${", i);
	    if (p == -1) {
		    // no more to expand. copy in any extra
		    if (i < max) {
		        sb.append(value.substring(i, max));
		    } 
		    // break out of loop
		    break scanner;
	    }
	    }
	return sb.toString();
    }

    public static String expandString(String src, Map<String,String> properties)
        throws Exception
    {
        return expand(src, properties);
    }

    public static String expandFile(String srcfile, Map<String,String> properties)
        throws Exception
    {
        FileInputStream instream = null;
        DataInputStream in = null;
        BufferedReader br = null;
        try
        {
            StringBuffer outbuf = new StringBuffer();
            instream = new FileInputStream(srcfile);
            in = new DataInputStream(instream);
            br = new BufferedReader(new InputStreamReader(in));

            //Read File Line By Line
            String strLine;
            while ((strLine = br.readLine()) != null)   {
                outbuf.append(expand(strLine, properties)).append("\n");
            }

            br.close();
            return outbuf.toString();
        }
        finally
        {
            if (in != null){
                try {
                    in.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
            if (br != null) {
                try {
                	br.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
            if (instream != null) {
                try {
                	instream.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
        }
    }

    public static void expandFiles(String srcfile, String dstfile)
        throws Exception
    {
        FileInputStream instream = null;
        FileOutputStream outstream = null;
        DataInputStream in = null;
        BufferedReader br = null;
        try
        {
            instream = new FileInputStream(srcfile);
            outstream = new FileOutputStream(dstfile);
            in = new DataInputStream(instream);
            br = new BufferedReader(new InputStreamReader(in));
            String strLine;
            //Read File Line By Line
            while ((strLine = br.readLine()) != null)   {
                strLine = expand(strLine, PaasContext.getProperties());
                outstream.write(strLine.getBytes());
                outstream.write('\n');
            }
            br.close();
        }
        finally
        {
            if (in != null) {
            	try {
            		in.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
                
            if (outstream != null){
            	try {
                    outstream.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
            
            if (instream != null) {
                try {
                	instream.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
            if (br != null) {
                try {
                	br.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
        }
    }
}
