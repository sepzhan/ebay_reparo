<%@page import="com.ebay.cloud.reparo.test.TestManager" %>
<%@include file="/header.jsp"%>
<%
TestManager tm = TestManager.getInstance();
%>
<div class="container-fluid">
    <h2>Testing Results</h2>
    <% if (tm.hasResults()) { %>
    <a href="/test/results.html">Regression Test Results</a>
    <% } %>
    <br/><br/>
    <% if (tm.isRunning()) { %>
        <b>Smoke tests are currently running...</b><br/>
        Refresh this page for status.<br/>
    <% } %>
    <% if (tm.isRunning() || tm.hasResults()) { %>
        <blockquote><pre><%=tm.getStatus()%></pre></blockquote>
    <% } %>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
