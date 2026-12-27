<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<div class="container-fluid">
    <h2>Service Outage Messages</h2>
    <table class="table table-condensed table-nonfluid"><thead>
    <tr><th>Error Code</th><th>Service</th><th>Error Message</th></tr>
    </thead><tbody>
    <% 
    int outageid = 500;
    int skip = 0;
    while (skip < 20) {
        final String msg = PaasContext.getProperty("ctx.outage." + outageid);
        if (StringUtils.isBlank(msg)) {
            skip++;
        } else {
            out.write("<tr valign=top><td>" + outageid + "</td><td>");
            out.write(PaasContext.getProperty("ctx.outage." + outageid + ".name"));
            out.write("</td><td>");
            out.write(msg);
            out.write("</td></tr>");
        }
        outageid++;
    }
    %>
    </tbody></table>
    <%@include file="../footer.jsp"%>
</div>
</body>
</html>
