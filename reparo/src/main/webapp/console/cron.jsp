<%@page import="java.util.List" %>
<%@page import="com.ebay.cloud.reparo.crontab.*" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Cron Tasks</h2>
<table border=0 cellpadding=2 cellspacing=2>
<tr><td><b>Label</b></td><td><b>Details</b></td></tr>
<%
List<CrontabEntry> list = Crontab.getInstance().getEntries();
if (list != null)
{
    for (CrontabEntry entry : list)
    {
%>
        <tr valign=top>
        <td nowrap><%=entry.getLabel()%></td>
        <td nowrap><%=entry.toString()%></td>
        </tr>
<%
    }
}
%>
</table>
</div>
<%@include file="footer.jsp"%>
