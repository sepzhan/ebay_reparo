<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() != 1) ?  null : it.getResult());
if (result == null) {
%>
    <b>CMS entity not found.</b>
<% 
} else {
    Entity cms = result.getSingle();
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-edit"></i> CMS <%=cms.getType()%> <%=cms.getName()%>
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table id="sTable" class="tablesorter table table-condensed">
            <thead><tr><th>Field</th><th></th><th>Value</th></tr></thead>
            <tbody>
            <% 
            for (String key : cms.getKeys()) { 
                String val = cms.get(key);
                boolean editable = !key.startsWith("_") &&
                    (StringUtils.isBlank(val) || !val.startsWith("[") || (val.indexOf('\n') > 0));
                // Ignore relationships
                if (!StringUtils.isBlank(val) && (val.indexOf("_type") >= 0)) {
                    continue;
                }
            %>
                <tr><td nowrap><%=key%></td><td>
                <% if (editable) { %>
                    <a href="#editcms" onclick="cmsEdit('<%=key%>', '<%=val%>');" data-toggle="modal"><i class="icon-edit"></i></a>
                <% } %>
                </td>
                <td width="90%"><%=val%></td></tr>
            <% } %>
            </tbody></table>
            </div>
        </div>
    </div>
    <div class="modal fade hide" id="editcms">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Update <%=cms.getType()%> <%=cms.getName()%></h3>
        </div>
        <form id="cms-form" method="post" 
            action="/reparo/cms/<%=cms.getType()%>/<%=cms.getName()%>"
            onsubmit="if($('#comment').val() == '') {alert('Please enter a comment');return false}">
        <div class="modal-body">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr><td>Field</td>
            <td><input id="field" type="text" class="input-xlarge" name="field" value=""></td></tr>
        <tr><td>Value</td>
            <td><input id="value" type="text" class="input-xlarge" name="value" value=""></td></tr>
        <tr><td>Comment</td>
            <td><input id="comment" type="text" class="input-xlarge" name="comment" value=""></td></tr>
        </table>
        </div>
        <div class="modal-footer">
        <button class="btn" data-dismiss="modal" aria-hidden="true">Cancel</button>
        <input class="btn btn-primary" type="submit" value="Update">
        </div>
        </form>
    </div>
<% } %>
</div>
<script type="text/javascript">
    $("#sTable").tablesorter({sortList: [[0,0]]});
    function cmsEdit(field, val) {
        $("#field").val(field);
        $("#value").val(val);
    }
</script>
<%@include file="../../apifooter.jsp"%>
