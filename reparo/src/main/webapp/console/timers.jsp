<%@page import="java.io.*" %>
<%@page import="java.util.*" %>
<%@page import="java.text.*" %>
<%@page import="com.ebay.cloud.reparo.config.*" %>
<%@page import="com.ebay.cloud.reparo.timer.*" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Timers</h2>
<%
    String type = request.getParameter("type");
    for (String name : RollingTimer.getAllTimerNames())
    {
        if ((type != null) && !name.startsWith(type))
            continue;
        out.print("<div class='row-fluid'>");
        Chart c = new Chart("timerCounter", name);
        c.generate(out);
        c = new Chart("timer", name);
        c.generate(out);
        out.print("</div>");
    }
%>
</div>
<%@include file="footer.jsp"%>
