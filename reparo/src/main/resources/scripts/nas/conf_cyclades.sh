#!/bin/bash

CYCLADES=$1
PORT=$2
SWITCH=$3
TICKET=$4


ssh root@$CYCLADES "/root/autoconfig.sh $PORT $SWITCH $TICKET"
if [[ $? -gt 0 ]]
then
  ssh root@$CYCLADES "/home/root/autoconfig.sh $PORT $SWITCH $TICKET"
  ## run archive
  nohup ssh root@$CYCLADES "/home/root/config.sh archive &> /dev/null" &
else
  ssh root@$CYCLADES "/root/archive.sh"
fi