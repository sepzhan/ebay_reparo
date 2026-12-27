<%@page import="java.io.*" %>
<%@page import="java.util.*" %>
<%@page import="java.text.*" %>
<%@page import="com.ebay.cloud.reparo.config.*" %>
<%@page import="com.ebay.cloud.reparo.util.*" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Grep Log File</h2>
    <form action="grep.jsp" method="POST">
    <div class="input-prepend">
    <span class="add-on"><i class="icon-search"></i></span><input id="Search" type="text" class="input-xxlarge" style="margin-bottom:0" name="arg" placeholder="term to search for in log" value=""/></div>
    </form>
<%
String arg = request.getParameter("arg");
if (!StringUtils.isBlank(arg)) {
    BufferedReader is = null;
    BufferedReader ie = null;
    try {
        File dir = new File(System.getProperty("catalina.base"), "logs");
        String path = dir.toString() + "/reparo.log";
        out.write("Grep [" + path + "]: " + arg + "\n<pre>");

        String[] cmd = { "grep", arg, path };
        Process p = Runtime.getRuntime().exec(cmd);
        is = new BufferedReader(new InputStreamReader(p.getInputStream()));
        ie = new BufferedReader(new InputStreamReader(p.getErrorStream()));

        String line;
        while ((line = is.readLine()) != null) {
            out.write(line);
            out.write("\n");
        }
        out.write("\n");
        while ((line = ie.readLine()) != null) {
            out.write("ERROR: ");
            out.write(line);
            out.write("\n");
        }
        out.write("</pre>");

    } catch (Exception e) {
        out.write("Failure grepping: " + e.getMessage());
        out.write("</pre>");
    } finally {
        try {
            if (is != null) {
                is.close();
            }
        } catch (Exception ioe) {
            //ignore
        }

        try {
            if (ie != null) {
                ie.close();
            }
        } catch (Exception ioe) {
            //ignore
        }
    }
}
%>
</div>
<%@include file="footer.jsp"%>
