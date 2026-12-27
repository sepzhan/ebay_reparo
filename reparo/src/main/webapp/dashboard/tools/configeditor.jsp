<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-barcode"></i> Properties Editor
        </div>
        <div class="box-table"><div class="content-inner">
        Select available property name from drop down list and update its value with new. The change will take effect immediately.
        <br/><br/>
        
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Property Name</b><br/></td><td>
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
		No editable properties available
		<%
			} else {
		%>
		
		<select id="selector-Names" class="span4 selector" style="width:500px; position: relative; margin-bottom: 30px;border:1px solid; border-color: #f5f5f5"
			name="propertyname"" onchange="loadProperty(this.options[this.selectedIndex].value)">
			<option value="">-- select --</option>			
			<%
				for (Entity sc : result.getResult()) {
			%>
			<option 
				value="<%=StringUtils.defaultString(sc.getName())%>"><%=StringUtils.defaultString(sc.getName())%></option>
			<%} %>
		</select>
		<%}%>
            </td></tr>
        <tr valign=top><td><b>Value</b><br/></td><td>
            <textarea id="pvalue" name="pvalue" class="span11" rows="18" required style="width:500px;"></textarea>
            </td></tr>
        </table>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" value="Update Value" onclick="updateproperty($('#selector-Names').val())">        
        <br/>
        <br/>
        </div></div>
    </div>
</div>
<script>
function loadProperty(name){	
	//alert(name);
	if(!name){				
		$("#pvalue").val('');
		return;
	}
	$.ajax({
		url : '/reparo/tools/loadproperty/'+name,
		processData : false,
		contentType : false,
		type : 'GET',
		dataType : 'JSON',
		cache : false,
		success : function(data){
			
			//alert(JSON.stringify(data.result.result[0]._name));
			$("#pvalue").val(data.result.result[0]._name);
            //load_power_data();
		},
		error : function(err){
			console.log(err);
		}
	});
}

function updateproperty(name){
	
	if($('#selector-Names').val() == '') {
		alert('Name not valid to update');
		$('#selector-Names').focus();
		return false;
	}
	
	if($('#pvalue').val() == '') {
		alert('Value not valid to update');
		$('#pvalue').focus();
		return false;
	}
		
	if(!confirm('Are you sure to update this property?')){
		return;
	}
	
	$.ajax({
        type:"POST",
        url :"/reparo/tools/updateproperty",
        data: JSON.stringify({'name':name,'value':$('#pvalue').val()}),
        contentType: "application/json",
        beforeSend:function(){
           
        },
        success:function(data){
        	if(data.status.statusCode == 200) {
        		alert('updated successfully');
            }else{
            	alert('update failed');              	
            } 
        },
        complete: function(XMLHttpRequest, textStatus){
            
        },
        error: function(){
        	alert('update failed');
        }
     });
	
}

</script>
<%@include file="../../apifooter.jsp"%>
