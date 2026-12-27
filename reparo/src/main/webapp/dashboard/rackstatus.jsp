<%@page import="java.util.List" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity rack = result.getSingle();
    pageContext.setAttribute("rack", rack);
%>
    <%@include file="helpers/rackheader.jsp"%>
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-briefcase"></i> Rack Status Management
        </div>

        <form method=POST action="/reparo/racks/status/<%=rack.getName()%>" onsubmit="if($('#rackstatus').val() == '') {alert('Please enter a change reason.');return false}"> 
        <div class="box-table">
        <div class="content-inner">
        <table class="table table-condensed">
        <tr><td nowrap><b>Health Status</b></td>
            <td><select name="rackstatus">
                <% 
                for (StateServerUtil.RACKSTATUS status : StateServerUtil.RACKSTATUS.values()) { 
                    if (status.toString().equals(rack.get(StateConstants.ADMINSTATUS))) {
                        continue;
                    }
                %>
                    <option value="<%=status.toString()%>"><%=status.toString()%></option>
                <% } %>
            </select>
            <br/><b>* Important:</b> Racks in Maintenance have no automation performed on their assets.
            </td></tr>
        <tr><td nowrap><b>Change Reason</b></td>
            <td><input id="rackstatus" type="text" class="input-xxlarge" style="position:relative;top:5px;width:530px;border:1px solid #ccc" name="reason" value=""></td></tr>
        <tr><td></td>
            <td colspan=2><input class="btn btn-primary" style="position:relative;top:10px;width:120px" type="submit" value="Modify Status"></td></tr>
        </table></div></div>
        </form>
    </div>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
