<%@page import="java.io.*" %>
<%@page import="java.util.*" %>
<%@page import="java.text.*" %>
<%@page import="com.ebay.cloud.reparo.config.*" %>
<%@page import="com.ebay.cloud.reparo.util.*" %>
<%@include file="nav.jsp"%>
<%
    long PAGE_SIZE = 20 * 1024;
    int p = ServletUtils.parseInt(request.getParameter("p"), 1);
%>
<div id="page">
<span style="float:right"><a href="grepall.jsp">Grep reparo.log</a></span>
<h2>Service Log File</h2>
<%
    String fileName = LOG.getLogger().getFileName();
    File file = new File(fileName);
    long fileLength = file.length();
    long bytesToSkip = fileLength - (PAGE_SIZE * p);
    if ((p == 0) || (bytesToSkip < 0))
        bytesToSkip = 0;

    // Display the top-line
    out.write("<pre><b>");
    if (bytesToSkip == 0)
    {
        out.write("&lt;&lt; &nbsp;");
        out.write("&lt; &nbsp;");
    } 
    else
    {
        out.write("<a href='log.jsp?p=0'>&lt;&lt;</a> &nbsp;");
        out.write("<a href='log.jsp?p=" + (p+1) + 
            "'>&lt;</a> &nbsp;");
    }

    out.write(" ");
    out.write(fileName);
    out.write(" ");

    if (bytesToSkip >= fileLength - PAGE_SIZE)
    {
        out.write("&nbsp; &gt;");
        out.write("&nbsp; &gt;&gt;");
    } 
    else
    {
        out.write("&nbsp; <a href='log.jsp?p=" + 
	        Math.max(1, p - 1) + "'>&gt;</a>");
        out.write("&nbsp; <a href='log.jsp?p=1'>&gt;&gt;</a>");
    }

    out.write("</b><hr/>");

    String line;
    int total = 0;
    LineNumberReader in = new LineNumberReader(new FileReader(fileName));
    in.skip(bytesToSkip);
    do
    {
        line = in.readLine();
        if (line != null)
        {
            total += line.length();
            out.println(line);
        }
    } while ((line != null) && (total < PAGE_SIZE));

    in.close();
    out.write("</pre>");
%>
</div>
<%@include file="footer.jsp"%>
