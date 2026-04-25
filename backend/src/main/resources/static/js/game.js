async function drawGame(lobbyInfo) {
    if (!lobbyInfo) return;

    if (lobbyInfo.status === 'ONGOING') {
        $('#game-state-container').css('display', 'block');
        renderAncientPanel(lobbyInfo);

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
    }

    if (lobbyInfo.agents) {
        renderInvestigatorProfile(lobbyInfo.agents);
    }
}

function renderAncientPanel(lobbyData) {
    const ancientId = lobbyData && lobbyData.ancientId ? lobbyData.ancientId : '';
    if (!ancientId) {
        $('#ancient-panel').hide();
        return;
    }
    const fullName = (staticData && staticData[ancientId + '.name']) ? staticData[ancientId + '.name'] : ancientId;
    const mid = Math.ceil(fullName.length / 2);
    const left = fullName.slice(0, mid).trimEnd();
    const right = fullName.slice(mid).trimStart();
    $('#ancient-name-left').text(left);
    $('#ancient-name-right').text(right);

    const mysteriesSolved = lobbyData.mysteriesSolved != null ? lobbyData.mysteriesSolved : 0;
    const elderTokens = lobbyData.elderTokens != null ? lobbyData.elderTokens : 0;
    $('#ancient-panel-progress').text('Mysteries solved: ' + mysteriesSolved + ' · Elder tokens: ' + elderTokens);

    const frontImage = staticData ? staticData[ancientId + '.image1'] : '';
    const backImage = staticData ? staticData[ancientId + '.image2'] : '';
    bindAncientTooltip('#ancient-name-left', frontImage);
    bindAncientTooltip('#ancient-name-right', backImage);
    $('#ancient-panel').show();
}

function bindAncientTooltip(selector, imagePath) {
    const $target = $(selector);
    $target.off('mouseenter mouseleave');
    if (!imagePath) {
        return;
    }
    $target.on('mouseenter', function (e) {
        const rect = e.currentTarget.getBoundingClientRect();
        const left = Math.round(rect.left);
        const top = Math.round(rect.bottom + 6);
        $('#ancient-image-tooltip').css({left: left + 'px', top: top + 'px'});
        $('#ancient-image-tooltip-img').attr('src', imagePath);
        $('#ancient-image-tooltip').show();
    });
    $target.on('mouseleave', function () {
        $('#ancient-image-tooltip').hide();
    });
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

    if (state.type === 'state_update' && state.agents) {
        renderInvestigatorProfile(state.agents);
        if (state.pendingInteraction) {
            renderInteractionRequest(state.pendingInteraction);
            return;
        }
    }

    // Hide interaction panel if regular state update arrives after action resolution.
    $('#interaction-panel').hide();
}

function nameForLocationId(id) {
    if (!id) {
        return '';
    }
    return (typeof staticData !== 'undefined' && staticData[id + '.name']) ? staticData[id + '.name'] : id;
}

function labelForOption(option) {
    if (option === 'CANCEL') {
        return 'Cancel';
    }
    if (['MOVE', 'REST', 'PREPARE_FOR_TRAVEL', 'ACQUIRE_ASSET'].indexOf(option) >= 0) {
        return option;
    }
    return nameForLocationId(option) || option;
}

function renderInitialSetup(payload) {
    const portals = payload.portals || [];
    const clues = payload.clues || [];
    const agents = payload.agents || [];

    $('#setup-summary').text(`Round ${payload.roundNumber || 1}: ${portals.length} portal(s), ${clues.length} clue(s)`);

    const $sa = $('#setup-agents');
    $sa.empty();
    if (agents.length) {
        agents.forEach(ag => {
            const here = nameForLocationId(ag.location) || ag.location || '—';
            $sa.append(
                $('<div>').text(
                    (ag.nickname || ag.id) + ': ' + (ag.investigatorId || '') + ' — here ' + here
                )
            );
        });
    }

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
    if (payload.agents) {
        renderInvestigatorProfile(payload.agents);
    }
}

/**
 * Health/sanity and acquired travel tickets (virtual bank — decks not shown).
 * Tickets block only when there is at least one ticket.
 */
function renderInvestigatorProfile(agents) {
    if (typeof userData === 'undefined' || !userData.id || !agents || !agents.length) {
        $('#investigator-profile').hide();
        return;
    }
    const me = agents.find(ag => ag.id === userData.id);
    if (!me || !me.investigatorId) {
        $('#investigator-profile').hide();
        return;
    }
    const ph = (staticData && staticData.profileTitle) || 'Your investigator';
    const hLabel = (staticData && staticData.profileHealth) || 'Health';
    const sLabel = (staticData && staticData.profileSanity) || 'Sanity';
    const tLabel = (staticData && staticData.profileTickets) || 'Travel tickets';
    $('#investigator-profile-title').text(ph);
    const invName = (staticData && staticData[me.investigatorId + '.name']) || me.investigatorId;
    $('#investigator-profile-name').text(invName);
    const maxH = me.maxHealth != null ? me.maxHealth : 0;
    const curH = me.currentHealth != null ? me.currentHealth : 0;
    const maxS = me.maxSanity != null ? me.maxSanity : 0;
    const curS = me.currentSanity != null ? me.currentSanity : 0;
    $('#investigator-profile-stats').text(
        hLabel + ': ' + curH + ' / ' + maxH + '  ·  ' + sLabel + ': ' + curS + ' / ' + maxS
    );
    const tickets = me.tickets;
    if (tickets && tickets.length > 0) {
        const $ul = $('#investigator-profile-tickets').empty();
        tickets.forEach(tid => {
            $ul.append($('<li>').text(tid));
        });
        $('#investigator-profile-tickets-label').text(tLabel);
        $('#investigator-profile-tickets-wrap').show();
    } else {
        $('#investigator-profile-tickets-wrap').hide();
    }
    $('#investigator-profile').show();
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
    const here = nameForLocationId(interaction.location) || interaction.location || '';
    const locHint = here ? ('Location: ' + here) : '';
    $('#interaction-board-hint').text(locHint);
    $('#interaction-prompt').text(interaction.prompt || '');

    const $options = $('#interaction-options');
    $options.empty();

    (interaction.options || []).forEach(option => {
        const $button = $('<button>')
            .addClass('interaction-option-btn')
            .text(labelForOption(option))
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