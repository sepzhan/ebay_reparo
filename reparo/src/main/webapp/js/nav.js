function extractPageName(hrefString) {
    if (hrefString.indexOf("?") >= 0) {
        var uarr = hrefString.split('?');
        hrefString = uarr[0];
    }

    var arr = hrefString.split('.');
    if (!arr || arr.length == 1) {
        return hrefString.toLowerCase();
    }
    arr = arr[arr.length-2].split('/');
    return arr[arr.length-1].toLowerCase();     
}
function setActiveMenu(arr, crtPage) {
    var found = false;
    if (crtPage == "0" || crtPage == null) {
        if (arr[0].parentNode.className != "inactive") {
            arr[0].parentNode.className = "active";
        }
        return;
    }
    for(var i=0; i < arr.length; i++) {
        if (extractPageName(arr[i].href) == crtPage) {
            found = true;
            if (arr[i].parentNode.className != "inactive") {
                arr[i].parentNode.className = "active";
            }
        }
    }
    if (!found) {
        if (arr[0].parentNode.className != "inactive") {
            arr[0].parentNode.className = "active";
        }
    }
}
function setPage(navid) {
    if(document.location.href) 
        hrefString = document.location.href;
    else
        hrefString = document.location;

    if (document.getElementById(navid)!=null) {
        setActiveMenu(document.getElementById(navid).getElementsByTagName("a"), extractPageName(hrefString));
    } 
}
