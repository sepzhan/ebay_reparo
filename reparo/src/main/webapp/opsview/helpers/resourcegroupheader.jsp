<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%
if (pageContext.getAttribute("resourcegroup") != null) {
    Entity hresourcegroup = (Entity)pageContext.getAttribute("resourcegroup");
%>
    <div>
    <%=hresourcegroup.getName()%></h4>
    <div class="navcog" style="display:inline;float:right"><ul class="nav nav-list">
        <li class="dropdown" id="view-<%=hresourcegroup.getName()%>">
        <a class="btn dropdown-toggle" data-toggle="dropdown" href="#n-<%=hresourcegroup.getName()%>">
        <i class="icon-cog"></i> <b class="caret"></b></a>
        <ul class="dropdown-menu pull-right">
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
                <li><a onClick="deleteResourceGroup('<%=hresourcegroup.getName()%>')" href="#">Delete ResourceGroup</a></li>
            <% } %>
        </ul></li>
    </ul></div>
    </div>
    
    <script type="text/javascript">
        function updateCB(ss, method) {
            if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
                handleSuccess(ss.JSON.status.message);
            }
        }
        
        function deleteResourceGroup(resourcegroupname) {
        	if(confirm('Are you sure you want to delete this resource group')) {
        		SS.call("resourcegroup/delete",
        	            {   
        	        		'resourcegroupname': resourcegroupname,
        	            },
        	              updateCB);	
        	}           
        }
	</script>
<% } %>


