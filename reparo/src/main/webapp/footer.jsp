<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="java.util.Calendar" %>
<% String login = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME); %>
<br style="clear:both"/>
<hr class="clear" />

<footer>
    <span style="float:right">&copy; <%=Calendar.getInstance().get(Calendar.YEAR)%> eBay Inc. |
        <i><%=PaasContext.getEnvironment()%> | <%=PaasContext.getAppName()%> |
        Bd-<%=PaasContext.getBuildId()%></i> | <%=PaasContext.getHostname()%> 
    </span>
    <a href="/">Home</a> 
    <!-- 
    | 
    <a href="/health/index.jsp">Health</a> |
    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
        <a href="/health/performance.jsp">Metrics</a> |
    <% } %>
    <a href="/health/runbook.jsp">Run Book</a> |

    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
        <a href="/test/index.jsp">Test Suite</a> |
    <% } %>
    <a href="/reparo/overview">Overview</a> |
    <a href="/reparo/wadl">APIs</a> | 
    <a href="/health/releasenotes.jsp">Release Notes</a> |
    <a href="/help/index.jsp">Help</a>
    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
        | <a href="/console/">Admin</a>
    <% } %>
     -->
</footer>
<br style="clear:both"/>
<script type="text/javascript">
  if (window.storeHeader !== undefined) {
    storeHeader.init(false, false, {
      // supportUrl: 'mailto:DL-eBay-Cloud-Remediation@corp.ebay.com',
      documentationUrl: 'https://reparo.stratus.ebay.com/help/'
    });
  }
</script>
