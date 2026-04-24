async function drawGame(lobbyInfo) {
    if (!lobbyInfo) return;

    if (lobbyInfo.gameStatus === 'ONGOING') {
        $('#game-state-container').css('display', 'block');
        // Set Ancient One card
        if (lobbyInfo.ancientId) {
            const ancientImage = staticData[lobbyInfo.ancientId + '.image1'];
            $('#ancient-one-card').attr('src', ancientImage).css('display', 'block');
        }

        // Clear and repopulate other investigators
        const $otherInvestigators = $('#other-investigators').empty();

        lobbyInfo.agents.forEach(agent => {
            if (agent.id !== userData.id && agent.investigatorId) {
                const investigatorImage = staticData[agent.investigatorId + '.image1'];
                $otherInvestigators.append(
                    $('<img>').addClass('other-investigator')
                        .attr('src', investigatorImage)
                        .attr('title', agent.name)
                );
            }
        });

        // Set current player's investigator
        const currentAgent = lobbyInfo.agents.find(ag => ag.id === userData.id);
        if (currentAgent?.investigatorId) {
            const investigatorImage = staticData[currentAgent.investigatorId + '.image1'];
            $('#player-investigator').attr('src', investigatorImage).css('display', 'block');
        }
    }
}

function updateGame(state) {
    if (!state) {
        return;
    }

    if (state.type === 'game_initialized') {
        renderInitialSetup(state);
        return;
    }

    if (state.type === 'interaction_request') {
        renderInteractionRequest(state);
        return;
    }

    // Hide interaction panel if regular state update arrives after action resolution.
    $('#interaction-panel').hide();
}

function renderInitialSetup(payload) {
    const portals = payload.portals || [];
    const clues = payload.clues || [];

    $('#setup-summary').text(`Round ${payload.roundNumber || 1}: ${portals.length} portal(s), ${clues.length} clue(s)`);

    const $portals = $('#setup-portals');
    $portals.empty();
    portals.forEach(portal => {
        const cityName = staticData[portal.cityId + '.name'] || portal.cityId;
        const $item = $('<div>').css({display: 'flex', 'align-items': 'center', gap: '6px'});
        if (portal.faceImage) {
            $item.append($('<img>').attr('src', portal.faceImage).css({width: '42px', height: '42px'}));
        }
        $item.append($('<span>').text(`Portal: ${cityName}`));
        $portals.append($item);
    });

    const $clues = $('#setup-clues');
    $clues.empty();
    clues.forEach(clue => {
        const cityName = staticData[clue.cityId + '.name'] || clue.cityId;
        const $item = $('<div>').css({display: 'flex', 'align-items': 'center', gap: '6px'});
        if (clue.faceImage) {
            $item.append($('<img>').attr('src', clue.faceImage).css({width: '42px', height: '42px'}));
        }
        $item.append($('<span>').text(`Clue: ${cityName}`));
        $clues.append($item);
    });

    $('#setup-panel').show();
}

function renderInteractionRequest(interaction) {
    if (!lobbyInfo || !lobbyInfo.id) {
        return;
    }

    // Show controls only for the current local player.
    if (interaction.agentId !== userData.id) {
        $('#interaction-panel').hide();
        return;
    }

    $('#interaction-title').text(interaction.title || 'Choose action');
    $('#interaction-prompt').text(interaction.prompt || '');

    const $options = $('#interaction-options');
    $options.empty();

    (interaction.options || []).forEach(option => {
        const $button = $('<button>')
            .addClass('interaction-option-btn')
            .text(option)
            .on('click', function () {
                sendInteractionAnswer(interaction.interactionId, option);
                // Avoid duplicate clicks for the same interaction.
                $options.find('button').prop('disabled', true);
            });
        $options.append($button);
    });

    $('#interaction-panel').show();
}

function sendInteractionAnswer(interactionId, answer) {
    if (!stompClient || !stompClient.connected || !lobbyInfo?.id) {
        alert('Not connected to game server');
        return;
    }

    stompClient.send(`/app/topic/lobby/${lobbyInfo.id}/answer`, {}, JSON.stringify({
        interactionId: interactionId,
        answer: answer
    }));
}