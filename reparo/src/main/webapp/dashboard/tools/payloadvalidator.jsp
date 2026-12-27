<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-barcode"></i> Payload Validator
        </div>
        <div class="box-table"><div class="content-inner">
        Payload validator takes payload as input. Reparo tool validates the payload and gives the SKU it matches or if the values 
        in payload matches with SKU selected.
        <br/><br/>
        <form method="POST" action="/reparo/sku/validate"
        onsubmit="if($('#assets').val() == '') {alert('Please enter one or more assets or racks');return false}">
        
        
        
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>SKU</b><br/></td><td>
            <%
			EntityResponse it = (EntityResponse) pageContext.findAttribute("it");
			String successMsg = it.getStatus().getMessage();
			EntityResult result = (it == null
					? null
					: (it.getResult() == null || it.getResult().getResult() == null
							|| it.getResult().getTotalNum() == 0) ? null : it.getResult());
			int size = 0;
			if (result == null) {
		%>
		No SKU information available
		<%
			} else {
		%>
		
		<select id="selector-firmwareNames" class="span4 selector" style="position: relative; margin-bottom: 30px;border:1px solid; border-color: #f5f5f5"
			name="skuname"">
			<option value="">unknown</option>			
			<%
				for (Entity sc : result.getResult()) {
			%>
			<option 
				value="<%=StringUtils.defaultString(sc.getName())%>"><%=StringUtils.defaultString(sc.getName())%></option>
			<%} %>
		</select>
		<%}%>
            </td></tr>
        <tr valign=top><td><b>Payload</b><br/></td><td>
            <textarea name="payload" class="span11" rows="18" required style="width:500px;"></textarea>
            </td></tr>
        </table>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Validate Payload">
        </form>
        <br/>
        
        </div></div>
    </div>
</div>
<%@include file="../../apifooter.jsp"%>
