#!/bin/bash

function screen_cleanup() {
    tmux kill-session
    #screen -ls | grep -v 'There' |  cut -d. -f1 | awk '{print $1}'| xargs kill -9 
    #screen -wipe
}

screen_cleanup
