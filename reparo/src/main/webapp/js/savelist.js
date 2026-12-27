//saved-list object
var savedList = new Object();
savedList.init = function () {
   this.items = new Object();
   var packed=this.getCookie("sl-reparo")
   if(packed && packed != "empty"){
      var splitItems = packed.split("^")
      if (splitItems) {
         for (var i = 0; i < splitItems.length; i++) {
            var parts = splitItems[i].split("=");
            if (parts && parts.length == 2) {
               this.items[unescape(parts[0])] = unescape(parts[1]);
            }
         }
         if (document.getElementById("savedListCount")) {
            var count = this.count();
            document.getElementById("savedListCount").childNodes[0].nodeValue=count;
         }
      }
   }
}
// leading zeros
savedList.lz = function(x) {
    var t = String(x);
    return t.length == 1 ? "0" + t : t;
}
savedList.edit = function(add, id) {
   var outState = 0;
   this.init();
   if (add && this.count() < 50) {
      var d = new Date();
      this.items[id] = '' + d.getFullYear() + this.lz(d.getMonth()+1) + this.lz(d.getDate()) + this.lz(d.getHours()) + this.lz(d.getMinutes()) + this.lz(d.getSeconds());
      outState = 1
   } else {
      delete this.items[id];
      outState = 0
   }
   this.setCookie("sl-reparo", this.toString(), 730, "/");

   if (document.getElementById("savedListCount")) {
      var count = this.count();
      document.getElementById("savedListCount").childNodes[0].nodeValue=count;
   }

   return outState;
}
savedList.contains = function(id) {
   return typeof(this.items[id]) != 'undefined';
}
savedList.toString = function () {
   var out="";
   for (id in this.items) {
      if (out!="") out += "^";
      out += escape(id) + "=" + escape(this.items[id]);
   }
   if (out=="") out="empty";
   return out;
}
savedList.get = function (typeid) {
   var out="";
   for (id in this.items) {
      if (id.indexOf(typeid) == 0) {
         if (out!="") out += " ";
         out += escape(id.substring(typeid.length));
      }
   }
   return out;
}
savedList.count = function (count) {
   if(count != undefined && count != null && count != '') return count;
   var s = this.getCookie("sl-reparo");
   if (s==null || s.length==0 || s=="empty") return 0;
   var parts = s.split("^");
   if (parts==null) return 0;
   return parts.length;
}
savedList.saved='';
savedList.saveIt='';
savedList.over = function(elem) {
    if(elem.className=='saveoff') elem.className='savehover';
}
savedList.over = function(elem) {
    if(elem.className=='savehover') elem.className='saveoff';
}
savedList.click = function(elem , external) {
	if(external != undefined && external != null){
		savedList.edit(false, elem);
	}else{
		var isAdd = (elem.className=='savehover'||elem.className=='saveoff');
	    var isAdded = savedList.edit(isAdd, elem.id);
	    elem.className=(isAdded?'saveon':'saveoff');

	    var msg = document.getElementById('msg' + elem.id);
	    if (msg) {
	        msg.childNodes[0].nodeValue=(isAdded?savedList.saved:savedList.saveIt);
	    }
	}
    
}
savedList.getCookie = function(name) {
   var start = document.cookie.indexOf(name+"=");
   var len = start+name.length+1;
   if ((!start) && (name != document.cookie.substring(0,name.length))) return null;
   if (start == -1) return null;
   var end = document.cookie.indexOf(";",len);
   if (end == -1) end = document.cookie.length;
   return unescape(document.cookie.substring(len,end));
}

savedList.setCookie = function(name,value,expires,path,domain,secure) {
    expires = expires * 60*60*24*1000;
    var today = new Date();
    var expires_date = new Date( today.getTime() + (expires) );
    var cookieString = name + "=" +escape(value) +
       ( (expires) ? ";expires=" + expires_date.toGMTString() : "") +
       ( (path) ? ";path=" + path : "") +
       ( (domain) ? ";domain=" + domain : "") +
       ( (secure) ? ";secure" : "");
    document.cookie = cookieString;
}

function writeSaveBox(id) {
    var inlist = savedList.contains(id);
    if (savedList.saved != '' || savedList.saveIt != '') {
        return '<span class="'+(inlist?"saveon":"saveoff")+'" id="'+id+'" onmouseover="savedList.over(this)" onmouseout="savedList.over(this)" onclick="savedList.click(this)"> <img style="vertical-align:top" width="17" height="13" src="/img/spacer.gif"><span class="msg" id="msg'+id+'">'+(inlist?savedList.saved:savedList.saveIt)+'</span></span>';
    } else {
        return '<span class="'+(inlist?"saveon":"saveoff")+'" id="'+id+'" onmouseover="savedList.over(this)" onmouseout="savedList.over(this)" onclick="savedList.click(this)"> <img style="vertical-align:top" width="20" height="20" src="/img/spacer.gif"></span>';
    }
}
