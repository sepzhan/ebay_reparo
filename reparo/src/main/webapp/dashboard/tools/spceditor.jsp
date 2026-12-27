<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="tools" />
</jsp:include>
<style type="text/css">

.content{
  height: 100px;
    
}
<%
	EntityResponse it = (EntityResponse) pageContext.findAttribute("it");
	EntityResult spcs = it.getResult();
  
%>
</style>
<div class="resultdata">
	<div class="span11" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-wrench"></i> SPC Editor
		</div>
		<% if(null == spcs || spcs.getResult().isEmpty()) {%>
		<div class="box-table">
		   <div class="content-inner">
		   	   <textarea id="spcContent" style="width: 80%;height: 150px;" placeholder="SPC Content"></textarea>
		   	   <input type="button" value = "Submit" class="btn btn-primary" onclick="add('empty')"/>
		   </div>
		</div>
		
		<%} else { %>
		<div class="box-table">
			<div class="content-inner">
			    <div style="float: right"><input type="button" class="btn btn-primary" value="Add" onclick="add('new')" style="margin-bottom: 10px;"></div>
				<table class="table table-striped table-condensed table-layout:fixed" cellpadding="0" id="spcs" style="width: 100%">
				        <tr>
				            <th>SPC</th>
							<th style="width: 80%;">Policy</th>
							<th>Action</th>
						</tr>
						<% for(Entity spc : spcs.getResult()) { %>
					
							<tr class="update">
							    <td><%=spc.getName()%></td>
								<td style="height: 100px;"><textarea class="content" readonly=readonly style="width: 70%;height: 90%;"><%=spc.get("policy") %></textarea></td>
								<td><input type="button" value="Edit" class="btn btn-primary" onclick="edit(this)"/> </td>
							</tr>
						
					    <%} %>

				</table>

			</div>
		</div>
        <%} %>


	</div>
</div>

<script type="text/javascript">
	function edit(Obj){
		var tr = $(Obj).closest('tr');
		var html = "<tr>"+$(tr).html()+"</tr>";
		var spcContent = $(tr).find("td:eq(1)").find("textarea[class='content']").val();
		var spc = $(tr).find("td:eq(0)").text();
		var clone = "<tr><td>"+spc+"</td><td style='height: 100px;'>"
		+"<textarea class='content' style='width:70%;height: 90%;'>"+spcContent+"</textarea>"
		+"<input type='hidden' value='"+html+"'/></td>"
		+"<td><input type='button' class='btn btn-primary' value='Save' onclick='save(this,\"update\")' style='margin-bottom:10px'> <input type='button' class='btn btn-primary' value='Cancel' onclick='cancel(this)'></td></tr>"
		$(tr).after(clone);
		$(tr).remove();
	}
	
	function cancel(Obj){
		var tr = $(Obj).closest('tr');
		if($(tr).attr("class") == 'create'){
			$(tr).remove();
		}else{
			var originaltr = $(tr).find('td:eq(1)').find('input[type="hidden"]').val();
			$(tr).after(originaltr);
			$(tr).remove();
		}
		
	}
	
	function add(type){
		if(type == 'new'){
			var tr = '<tr  class="create"><td></td>'+
        	'<td style="height: 100px;"><textarea class="content" style="width: 70%;height: 90%;"></textarea></td>'+
        	'<td>'+
        	    '<input type="button" class="btn btn-primary" value="Save" onclick="save(this,\'add\')" style="margin-bottom:10px;"/> '+
        	    '<input type="button" class="btn btn-primary" value="Cancel" onclick="cancel(this)"/>'+
        	'</td></tr>';
        	$('#spcs').prepend(tr);
	    }else{
	    	var spc = $('#spcContent').val();
	    	$.post('/reparo/tools/newspc',{'content':spc},function(data){
	    		if(data.status.statusCode == 200){
	    			window.location.href = '/reparo/tools/getspcs'
	    		}else{
	    			alert(data.status.message);
	    		}
	    	});
	    }
	}
	
	function save(Obj,action){
		var tr = $(Obj).closest('tr');
		var content = $(tr).find('td:eq(1)').find('textarea[class="content"]').val();
		var spc = '';
		if(action == 'update'){
			spc = $(tr).find('td:eq(0)').text();
		}else{
			try {
				spc = JSON.parse(content).spc_fqdn;
			} catch (e) {
				alert('invalid json format');
				return;
			}
			
		}
		
		$.post('/reparo/tools/updateoraddspc/'+action,{'content':content,'spc':spc},function(data){
			if(data.status.statusCode == 200){
				var updatedtr = "<tr><td>"+JSON.parse(content).spc_fqdn+"</td><td style='height: 100px;'>"
					+"<textarea class='content' readonly=readonly style='width:70%;height: 90%;'>"+content+"</textarea></td>"
					+"<td><input type='button' value='Edit' class='btn btn-primary' onclick='edit(this)'></td>"
				$(tr).after(updatedtr);
				$(tr).remove();
			}else{
				alert(data.status.message);
			}
		});
	}
	
	$(function(){
		$('.content').each(function(){
			var json = JSON.parse($(this).val());
			$(this).html(JSON.stringify(json, undefined, 2));
		});
		
	});
</script>
<%@include file="../../apifooter.jsp"%>
