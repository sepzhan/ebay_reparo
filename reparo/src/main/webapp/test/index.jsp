<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.test.TestManager" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<%
TestManager tm = TestManager.getInstance();
String[] tests = request.getParameterValues("tests");
String method = request.getParameter("method");
if ("smokeTest".equalsIgnoreCase(method) && tests != null) {
    tm.smokeTest(StringUtils.join(tests, ','),
        (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME),
        ServletUtils.getCookie(request, LoginUtil.AUTH_COOKIE_NAME));
}
if("cmsSmokeTest".equalsIgnoreCase(method)) {
	tm.cmsSmokeTest();
}
%>
<div class="container-fluid">
    <%@include file="../notify.jsp"%>
    <span style="float:right"><a href="/gitlog.txt">GIT Log</a></span>
    <h2>Test Suite...</h2>
        <% if (tm.isRunning() || tm.hasResults()) { 
        	 if ("cmsSmokeTest".equalsIgnoreCase(method)) {
        %>
        	    <a href="cmsresults.jsp">View Test Results</a><br/>
        <% 	 } else { %>
                <a href="results.jsp">View Test Results</a><br/>
        <% 	 }
          } 
        %>
        <hr/>
        <% if (!tm.isRunning()) { %>
            <form method="POST" action="index.jsp">
            <input type="hidden" name="method" value="smokeTest">
            <input type="hidden" name="tests" value="APITest"/> 
            <input class="btn btn-info" style="width: 300px !important" type="submit" value="SmokeTest APIs">
            </form>

            <form method="POST" action="index.jsp">
            <input type="hidden" name="method" value="smokeTest">
            <input type="hidden" name="tests" value="NavigatorTest"/> 
            <input class="btn btn-info" style="width: 300px !important" type="submit" value="Navigator API + Index">
            </form>
            
            <form method="POST" action="index.jsp">
            <input type="hidden" name="method" value="smokeTest">
            <input type="hidden" name="tests" value="CMSRackTest"/> 
            <input class="btn btn-info" style="width: 300px !important" type="submit" value="Compare Racks and Assets ODB/CMS">
            </form>

            <form method="POST" action="index.jsp">
            <input type="hidden" name="method" value="smokeTest">
            <input type="hidden" name="tests" value="CMSSkuTest"/> 
            <input class="btn btn-info" style="width: 300px !important" type="submit" value="Compare SKUs in ODB to CMS">
            </form>
            
            <form method="POST" action="index.jsp">
            <input type="hidden" name="method" value="smokeTest">
            <input type="hidden" name="tests" value="CMSNodeServerTest"/> 
            <input class="btn btn-info" style="width: 300px !important" type="submit" value="Compare NodeServers in ODB to CMS">
            </form>
            
            <form method="POST" action="index.jsp">
            <input type="hidden" name="method" value=cmsSmokeTest>
            <input class="btn btn-info" style="width: 300px !important" type="submit" value="Compare ODB/CMS">
            </form>

            <form method="POST" action="index.jsp">
            <input type="hidden" name="method" value="smokeTest">
            <input type="hidden" name="tests" value="DHCPTest"/> 
            <input class="btn btn-info" style="width: 300px !important" type="submit" value="DHCP Test on <%=PaasContext.getProperty("smoketest.dhcp.assetid")%>">
            </form>

            <form method="POST" action="index.jsp">
            <input type="hidden" name="method" value="smokeTest">
            <input type="hidden" name="tests" value="IAASTest"/> 
            <input class="btn btn-info" style="width: 300px !important" type="submit" value="IAAS Job ID Test">
            </form>
            
            <form method="POST" action="index.jsp">
            <input type="hidden" name="method" value="smokeTest">
            <input type="hidden" name="tests" value="DiscoveryTest"/> 
            <input class="btn btn-info" style="width: 300px !important" type="submit" value="Discovery Test">
            </form>
            
            <form method="POST" action="index.jsp">
            <input type="hidden" name="method" value="smokeTest">
            <input type="hidden" name="tests" value="FQDNTest"/> 
            <input class="btn btn-info" style="width: 300px !important" type="submit" value="FQDN Test">
            </form>
            
			<form method="POST" action="index.jsp">
			<input type="hidden" name="method" value="smokeTest">
			<input type="hidden" name="tests" value="NetDbTest"/> 
			<input class="btn btn-info" style="width: 300px !important" type="submit" value="NetDb Test">
			</form>

            <% if (!PaasContext.isProduction()) { %>
                <form method="POST" action="index.jsp">
                <input type="hidden" name="method" value="smokeTest">
                <input type="hidden" name="tests" value="UnifiedDnsTest"/> 
                <input class="btn btn-info" style="width: 300px !important" type="submit" value="Dns Test">
                </form>
            <% } %>
            
            <form method="POST" action="index.jsp">
			<input type="hidden" name="method" value="smokeTest">
			<input type="hidden" name="tests" value="IPMITest"/> 
			<input class="btn btn-info" style="width: 300px !important" type="submit" value="IPMI Test">
			</form>
        <% } else { %>
            <b>Tests running...</b> (click on View Test Results)
        <% } %>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
