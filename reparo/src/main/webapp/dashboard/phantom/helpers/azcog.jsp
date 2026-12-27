<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.monitors.MonitorConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%
if (pageContext.getAttribute("az") != null) {
    Entity azcog = (Entity)pageContext.getAttribute("az");
%>
    <div class="navcog" style="display:inline;float:right"><ul class="nav nav-list">
    <li class="dropdown" id="az-<%=azcog.getName()%>">
        <a class="btn dropdown-toggle" data-toggle="dropdown" href="#n-<%=azcog.getName()%>">
        <i class="icon-cog"></i> <b class="caret"></b></a>
        <ul class="dropdown-menu pull-right">
        	<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
        		<li><a href="/reparo/phantom/status/<%=azcog.getName()%>?page=/dashboard/phantom/Capadd.jsp">Add Capacity</a> </li>
            <% } %>
            <% if (azcog.contains("foreman_endpoint")) { %>
                <li><a target=_blank href="<%=azcog.get("foreman_endpoint")%>">Foreman</a></li>
            <%  } %>
            <% if (PaasContext.getProperty("grafana.uri") != null) { %>
            	<li><a target=_blank href="<%=PaasContext.getProperty("grafana.uri")%>">Grafana</a></li>
            <%  } %>	
            <% if (azcog.contains("zabbix_endpoint")) { %>
                <li><a target=_blank href="<%=azcog.get("zabbix_endpoint")%>">Zabbix</a></li>
            <%  } else if (PaasContext.getProperty("zabbix." + azcog.getName() + ".uri") != null) { %>
                <li><a target=_blank href="<%=PaasContext.getProperty("zabbix." + azcog.getName() + ".uri")%>">Zabbix</a></li>
            <%  } %>
        </ul></li>
    </ul></div>
<% } %>
