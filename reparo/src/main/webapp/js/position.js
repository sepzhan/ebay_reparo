/**
 * define method to get mouse position when click on page.
 */
function MousePosition() {

}

MousePosition.prototype.mousePosition = function(ev) {
	ev = ev || window.event;
	if (ev.pageX || ev.pageY) {
		return {
			x : ev.pageX,
			y : ev.pageY
		};
	}
	return {
		x : ev.clientX + document.body.scrollLeft - document.body.clientLeft,
		y : ev.clientY + document.body.scrollTop - document.body.clientTop
	};

}

MousePosition.prototype.getX = function(obj) {
	var parObj = obj;
	var left = obj.offsetLeft;
	while (parObj = parObj.offsetParent) {
		left += parObj.offsetLeft;
	}
	return left;
}

MousePosition.prototype.getY = function(obj) {
	var parObj = obj;
	var top = obj.offsetTop;
	while (parObj = parObj.offsetParent) {
		top += parObj.offsetTop;
	}
	return top;
}

MousePosition.prototype.getRelativeX = function(event, obj){
	// change jquery object to dom object
	var oDiv = $(obj)[0];
    var left=this.getX(oDiv);  
    var x = event.clientX-left+document.body.scrollLeft;
    return x;
}

MousePosition.prototype.getRelativeY = function(event, obj){
	// change jquery object to dom object
	var oDiv = $(obj)[0];
    var top=this.getY(oDiv);
    var y = event.clientY-top+document.body.scrollTop;
    return y;
}

MousePosition.prototype.test = function(str){
	console.log(str);
}