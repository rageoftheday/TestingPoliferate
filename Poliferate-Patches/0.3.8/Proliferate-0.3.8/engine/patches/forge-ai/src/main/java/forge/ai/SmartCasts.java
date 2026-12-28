package forge.ai;

import java.util.Set;
import java.util.function.BiPredicate;

import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

/**
 * Proliferate (0.3.6): about 2,400 cards say "AI:RemoveDeck:All" in their script and the normal AI drops all their spells and abilities
 * from its choices. Many of those marks are old: the AI plays the card well enough today. This says which marks it may ignore.
 * Forge's card files stay as they are.
 */
public final class SmartCasts {
    /** (seat, card name) -> may the mark be ignored? Only for the tool that tries the cards out (bridge/test AiCastScreen). */
    public static volatile BiPredicate<Player, String> test;

    /** The cards the AI plays in spite of the mark. Each was tried on boards of its own (AiCastScreen, AiCastTests). */
    static final Set<String> PLAYS = Set.of("""
            Wild Magic Surge
            Shred Memory
            Grinning Ignus
            Lion's Eye Diamond
            Isochron Scepter
            High Tide
            Bubbling Muck
            Demonic Consultation
            Spoils of the Vault
            Past in Flames
            Scroll Rack
            Ad Nauseam
            Final Fortune
            Last Chance
            Warrior's Oath
            Tortured Existence
            Praetor's Grasp
            Scheming Symmetry
            Minds Aglow
            Master Warcraft
            Synthetic Destiny
            Mass Polymorph
            Disaster Radius
            Wave of Reckoning
            Abundance
            Aethersnatch
            Altar of Dementia
            Assault Suit
            Bane of the Living
            Beast Within
            Biomass Mutation
            Black Sun's Zenith
            Bolt Bend
            Bosh, Iron Golem
            Call the Coppercoats
            Carpet of Flowers
            Cataclysmic Gearhulk
            Chainer, Nightmare Adept
            Champion of Stray Souls
            Clock of Omens
            Commandeer
            Copy Enchantment
            Corpse Augur
            Curse of Chaos
            Curse of the Swine
            Daretti, Scrap Savant
            Darksteel Mutation
            Dawnglare Invoker
            Deadly Tempest
            Decree of Pain
            Deflection
            Devoted Druid
            Disciple of Bolas
            Divert
            Eater of Hope
            Embercleave
            Emrakul, the Promised End
            Epic Experiment
            Faithless Looting
            Fresh Meat
            Gaze of Granite
            Ghave, Guru of Spores
            Gitaxian Probe
            Goblin Bombardment
            Goblin Recruiter
            Goblin Welder
            Greater Good
            Hull Breach
            Hunter's Insight
            Illusionist's Gambit
            Imp's Mischief
            Izzet Chemister
            Jolrael, Mwonvuli Recluse
            Kenrith's Transformation
            Kiora's Follower
            Krark-Clan Ironworks
            Magus of the Wheel
            Manifold Key
            Marshal's Anthem
            Meddle
            Mindbreak Trap
            Mirage Mirror
            Mirror Entity
            Misdirection
            Mishra's Bauble
            Misleading Signpost
            Mizzix's Mastery
            Mystic Confluence
            Nightmare Unmaking
            Nyx Weaver
            Oblivion Stone
            Oreskos Explorer
            Patriarch's Bidding
            Phyrexian Reclamation
            Profane Command
            Rakdos Charm
            Rebound
            Reconnaissance
            Redirect
            Reins of Power
            Run Away Together
            Selvala, Explorer Returned
            Shunt
            Springleaf Drum
            Strionic Resonator
            Swerve
            Sylvan Library
            Sylvan Offering
            Sylvan Safekeeper
            Throes of Chaos
            Toxic Deluge
            Trading Post
            Tragic Arrogance
            Treacherous Terrain
            Viscera Seer
            Wild Ricochet
            Abyssal Persecutor
            Acorn Catapult
            Act of Authority
            Aeon Chronicler
            Aeon Engine
            Aethermage's Touch
            Alliance of Arms
            Angel of Salvation
            Archon of Valor's Reach
            Ashling the Pilgrim
            Aven Mimeomancer
            Barter in Blood
            Bathe in Light
            Benevolent Offering
            Blood Rites
            Bloodthirsty Adversary
            Boltbender
            Brass Squire
            Brave the Elements
            Breath of Fury
            Carnage Altar
            Cauldron of Souls
            Chromeshell Crab
            Collective Voyage
            Commune with Lava
            Confiscation Coup
            Cream of the Crop
            Creeping Renaissance
            Crown of Doom
            Dance of the Manse
            Dauntless Escort
            Divine Reckoning
            Djinn Illuminatus
            Djinn of Infinite Deceits
            Djinn of Wishes
            Dominate
            Domineering Will
            Doomsday Confluence
            Drawn from Dreams
            Dregs of Sorrow
            Dulcet Sirens
            Eight-and-a-Half-Tails
            Elsewhere Flask
            Entrancing Melody
            Esix, Fractal Bloom
            Evolution Charm
            Evolutionary Leap
            Eye of Doom
            Fiery Gambit
            Firespout
            Flickerform
            Flickering Ward
            Footbottom Feast
            Frenetic Sliver
            Ghoulcaller Gisa
            Gideon Jura
            Gideon, Champion of Justice
            Gift of Doom
            Goblin Archaeologist
            Goblin Cadets
            God-Eternal Bontu
            Grab the Reins
            Grell Philosopher
            Grimoire of the Dead
            Grixis Charm
            Harsh Mercy
            Havengul Lich
            Hua Tuo, Honored Physician
            Immoral Bargain
            Immovable Rod
            Improbable Alliance
            Incandescent Soulstoke
            Incite Rebellion
            Infernal Offering
            Inkfathom Witch
            Intellectual Offering
            Ion Storm
            Jar of Eyeballs
            Jund Charm
            Kami of Ancient Law
            Karplusan Minotaur
            Kheru Spellsnatcher
            Knollspine Dragon
            Lady Evangela
            Lavabrink Floodgates
            Long-Term Plans
            Magma Giant
            Magmatic Insight
            Magus of the Candelabra
            Manascape Refractor
            Marauding Raptor
            Marsh Flitter
            Masterful Replication
            Mirror of the Forebears
            Mission Briefing
            Moonlight Bargain
            Nahiri, the Lithomancer
            Nantuko Cultivator
            Netherborn Altar
            Night Soil
            Nightshade Assassin
            Nullmage Shepherd
            Ob Nixilis of the Black Oath
            Obscuring Aether
            Odric, Master Tactician
            Overcharged Amalgam
            Patron of the Nezumi
            Pavel Chekov, First Posting
            Peel from Reality
            Perpetual Timepiece
            Phyrexian Plaguelord
            Phyrexian Processor
            Plague Boiler
            Polymorphist's Jest
            Portal Mage
            Predict
            Primordial Mist
            Prismatic Strands
            Promise of Power
            Proteus Staff
            Psionic Ritual
            Quagmire Druid
            Read the Runes
            Recurring Insight
            Reshape
            Sacred Mesa
            Scrap Mastery
            Selesnya Eulogist
            Serene Master
            Shaper Parasite
            Shared Fate
            Shared Trauma
            Shielded by Faith
            Single Combat
            Skeletal Scrying
            Skyship Plunderer
            Slate of Ancestry
            Slaughter the Strong
            Slobad, Goblin Tinkerer
            Snakeform
            Soothsaying
            Space Beleren
            Spelltwine
            Squallmonger
            Squee's Revenge
            Strategic Planning
            Stronghold Assassin
            Sudden Demise
            Suffer the Past
            Surveyor's Scope
            Sword of the Paruns
            Syr Elenora, the Discerning
            Tahngarth, First Mate
            Taigam, Sidisi's Hand
            Tergrid's Shadow
            Titan's Presence
            Trench Gorger
            Turn to Frog
            Vanishing
            Vault 21: House Gambit
            Vedalken Plotter
            Vish Kal, Blood Arbiter
            Wake the Dead
            Wall of Limbs
            Willbender
            Winding Way
            Winter, Cynical Opportunist
            Xenagos, the Reveler
            Zedruu the Greathearted
            Zombie Infestation
            Zur's Weirding
            Pact of the Serpent
            Selective Obliteration
            Fire Covenant
            Profane Transfusion
            Call for Aid
            Cruel Entertainment
            Hellish Rebuke
            Memory Plunder
            Life's Legacy
            Momentous Fall
            Summary Dismissal
            Time Stop
            Armed and Armored
            Marath, Will of the Wild
            Acidic Soil
            Act on Impulse
            Adanto Vanguard
            Aether Shockwave
            Afterlife Insurance
            Aggressive Mining
            Akroma's Blessing
            Akul the Unrepentant
            Alrund, God of the Cosmos
            Altar of the Wretched
            Amoeboid Changeling
            Angel's Trumpet
            Animation Module
            Aphetto Alchemist
            Aquamoeba
            Aquitect's Will
            Araumi of the Dead Tide
            Artificer's Intuition
            Avacyn, Guardian Angel
            Avarice Totem
            Axis of Mortality
            Bag of Holding
            Balthor the Defiled
            Bamboozling Beeble
            Baron Helmut Zemo
            Barrenton Medic
            Basal Sliver
            Basal Thrull
            Bazaar Trader
            Behold the Beyond
            Birchlore Rangers
            Blasting Station
            Blazing Shoal
            Blood Celebrant
            Blood Vassal
            Bloodflow Connoisseur
            Bog Witch
            Bond of Agony
            Bonds of Mortality
            Brand
            Brave-Kin Duo
            Brutalizer Exarch
            Burn at the Stake
            Callous Oppressor
            Calming Verse
            Candelabra of Tawnos
            Cartel Aristocrat
            Cephalid Broker
            Cephalid Illusionist
            Chamber of Manipulation
            Chandra Ablaze
            Chandra, Pyromaster
            Chromatic Sphere
            Cinderhaze Wretch
            Coalhauler Swine
            Compulsion
            Conspiracy
            Contagion
            Contingency Plan
            Contraband Livestock
            Corrupted Grafstone
            Cranial Archive
            Credit Voucher
            Cryptic Gateway
            Crystal Shard
            Culling Dais
            Cuombajj Witches
            Curfew
            Curse of Echoes
            Cursecloth Wrappings
            Cytoplast Manipulator
            Dakra Mystic
            Dangerous Wager
            Daring Thief
            Dark Privilege
            Darkheart Sliver
            Dazzling Reflection
            Deadpool, Trading Card
            Debt of Loyalty
            Deceiver of Form
            Delif's Cone
            Demonmail Hauberk
            Desolation
            Detritivore
            Devouring Greed
            Diabolic Revelation
            Diamond Lion
            Dimir Charm
            Dimir Doppelganger
            Dimir Machinations
            Discontinuity
            Disrupting Shoal
            Distorting Lens
            Divergent Equation
            Divining Witch
            Dizzy Spell
            Doubling Cube
            Dovin, Hand of Control
            Dragon Throne of Tarkir
            Dream Stalker
            Dream's Grip
            Drowned Rusalka
            Dwarven Armorer
            Dwarven Recruiter
            Earthcraft
            Ebonblade Reaper
            Emerald Charm
            Endless Horizons
            Endless Whispers
            Endling
            Energy Arc
            Energy Chamber
            Enervate
            Engineered Explosives
            Ensnare
            Ertai's Meddling
            Experiment Kraj
            Extract
            Eye of Ojer Taq
            Eye of the Storm
            Fabrication Foundry
            Faith's Shield
            Fanatical Devotion
            Faramir, Prince of Ithilien
            Fascination
            Fatestitcher
            Feed the Pack
            Field of Dreams
            Fighting Chance
            Firemind Vessel
            Flurry of Wings
            Flux
            Folio of Fancies
            Food Chain
            Force of Virtue
            Fortitude
            Fury Charm
            Gaea's Blessing
            Garth One-Eye
            Generator Servant
            Ghoulcaller's Chant
            Gibbering Descent
            Glare of Subdual
            Goblin Bangchuckers
            Goblin Diplomats
            Gravepurge
            Greenseeker
            Grenzo, Dungeon Warden
            Grid Monitor
            Gustha's Scepter
            Head Games
            Heap Doll
            Heart Warden
            Heartwarming Redemption
            Heritage Druid
            Hew the Entwood
            Hex Parasite
            Hidden Strings
            Hobbit's Sting
            Homing Sliver
            Ib Halfheart, Goblin Tactician
            Ideas Unbound
            Ill-Gotten Gains
            Illusion of Choice
            Imagecrafter
            Infernal Tutor
            Innocent Blood
            Intervention Pact
            Intimidation Bolt
            Island Sanctuary
            Jace, the Living Guildpact
            Jade Monolith
            Jalira, Master Polymorphist
            Jandor's Saddlebags
            Jester's Cap
            Jetfire, Ingenious Scientist
            Jhoira of the Ghitu
            Jinxed Idol
            Jolt
            Journey of Discovery
            Karn, Silver Golem
            Kaya, Ghost Assassin
            Kazuul's Toll Collector
            Keeper of Progenitus
            Kiku, Night's Flower
            Kill Switch
            Knacksaw Clique
            Krosan Restorer
            Lantern of Insight
            Last-Ditch Effort
            Legerdemain
            Liar's Pendulum
            Lieutenant Kirtar
            Lim-D\u00fbl's Vault
            Llanowar Druid
            Lobelia Sackville-Baggins
            Lotus Blossom
            Magmatic Channeler
            Magus of the Jar
            Mana Clash
            Mana Short
            Manabond
            Manamorphose
            March of the Drowned
            Martyr of Sands
            Martyr's Cause
            Meltdown
            Memory Jar
            Memory's Journey
            Metalworker
            Mind Games
            Mind Slash
            Mindlink Mech
            Mindslaver
            Minions' Murmurs
            Mischievous Quanar
            Mitotic Manipulation
            Mogg Raider
            Moment of Silence
            Monitor Monitor
            Morality Shift
            Myojin of Life's Web
            Myojin of Seeing Winds
            Myr Landshaper
            Mythos of Snapdax
            Nahiri's Lithoforming
            Nature's Chosen
            Necrodominance
            Necromancer's Stockpile
            Need for Speed
            Nemata, Grove Guardian
            Nethergoyf
            New Frontiers
            Night Shift of the Living Dead
            Nomads en-Kor
            Nostalgic Dreams
            Nullmage Advocate
            Nullstone Gargoyle
            Obeka, Brute Chronologist
            Oblivion Crown
            Oboro Breezecaller
            Omnath, Locus of Mana
            Omnibian
            Ooze Flux
            Opposition
            Orcish Lumberjack
            Ore-Rich Stalactite
            Ormos, Archive Keeper
            Orzhov Charm
            Otherworld Atlas
            Outrider en-Kor
            Overeager Apprentice
            Overmaster
            Pact of the Titan
            Panoptic Mirror
            Paradigm Shift
            Parallax Wave
            Parallel Thoughts
            Parker Luck
            Patron of the Moon
            Patron of the Orochi
            Peacekeeper
            Peek
            Perplexing Chimera
            Phelddagrif
            Phyrexian Devourer
            Phyrexian Negator
            Pili-Pala
            Plaguemaw Beast
            Plunge into Darkness
            Polymorph
            Price of Glory
            Primal Adversary
            Prismite
            Profaner of the Dead
            Psychic Possession
            Psychic Surgery
            Psychic Vortex
            Psychotic Episode
            Puca's Mischief
            Pulsemage Advocate
            Puppet Strings
            Puppet's Verdict
            Puppeteer
            Putrid Imp
            Pyxis of Pandemonium
            Quest for Pure Flame
            Quicken
            Quicksilver Elemental
            Raiding Schemes
            Rally the Ancestors
            Recall
            Reckless Barbarian
            Reprocess
            Reset
            Retraced Image
            Retribution of the Ancients
            Reverent Mantra
            Ria Ivor, Bane of Bladehold
            Rift Elemental
            Righteous Aura
            Rites of Refusal
            Rug of Smothering
            Ruric Thar, the Unbowed
            Saffi Eriksdotter
            Sage of Hours
            Saheeli's Lattice
            Sanctum Prelate
            Saproling Cluster
            Sarulf, Realm Eater
            Savage Beating
            Scapegoat
            Scapeshift
            Scourge of Skola Vale
            Scout's Warning
            Scrounging Bandar
            Second Wind
            See Beyond
            Seedtime
            Serum Powder
            Setessan Tactics
            Shaman en-Kor
            Shapesharer
            Shattered Perception
            Sheltering Ancient
            Shields of Velis Vel
            Shinen of Life's Roar
            Signal the Clans
            Simic Manipulator
            Skirge Familiar
            Slaughter Pact
            Sokrates, Athenian Teacher
            Soldevi Adnate
            Solidarity
            Soul Channeling
            Soul Conduit
            Soul's Grace
            Soul's Might
            Soulbright Flamekin
            Spark of Creativity
            Spawning Pit
            Spectral Adversary
            Spellshock
            Spellweaver Helix
            Squandered Resources
            Static Orb
            Steal Enchantment
            Steel Golem
            Storage Matrix
            Strands of Night
            Sultai Ascendancy
            Summoner's Egg
            Sunbird Standard
            Sundial of the Infinite
            Swashbuckler Extraordinaire
            Synthesis Pod
            Taigam's Scheming
            Tainted Adversary
            Tainted Aether
            Tamiyo, Collector of Tales
            Tectonic Break
            Teferi's Veil
            Tel-Jilad Stylus
            Telepathy
            The Enigma Jewel
            The Kingpin of Crime
            The Royal Scions
            Thermopod
            Thieves' Auction
            Thought Courier
            Thought Lash
            Thoughtpicker Witch
            Tidal Bore
            Tidal Warrior
            Tideforce Elemental
            Timebender
            Tinder Wall
            Titans' Nest
            Tolarian Winds
            Trade Routes
            Tranquil Frillback
            Trickery Charm
            Truce
            Turbulent Dreams
            Twiddle
            Twitch
            Unbender Tine
            Uncage the Menagerie
            Unnatural Selection
            Urza's Bauble
            Vedalken Squirrel-Whacker
            Veil of Secrecy
            Vexing Shusher
            Vitalize
            Voidmage Apprentice
            Voidmage Prodigy
            Vona's Hunger
            Walk the Aeons
            War Tax
            Warrior en-Kor
            Weird Harvest
            Whirlpool Warrior
            Wild Guess
            Winds of Change
            Windshaper Planetar
            Wings of Hubris
            Winter Sky
            Wirewood Symbiote
            Wizard's Rockets
            Words of Waste
            Words of Wilding
            Words of Wind
            Words of Worship
            Xenograft
            Xenosquirrels
            Yurlok of Scorch Thrash
            Zombie Trailblazer
            Aether Snap
            Reverse the Sands
            Whirlpool Whelm
            Mystic Barrier
            Ride the Avalanche
            Order of Succession
            Merciful Mandate
            Refuse // Cooperate
            Hour of Eternity
            Surreal Memoir
            Radiant Flames
            Desolation Giant
            Tuvok, Chief Tactical Officer
            Cleansing Beam
            Sudden Spoiling
            Quirion Ranger
            Sacrifice
            Summoner's Pact
            Burnt Offering
            Autumn's Veil
            Ghostway
            Oubliette
            Mystic Reflection
            Retraction Helix
            Turnabout
            Undying Evil
            Moonmist
            Cerulean Wisps
            Scryb Ranger
            Sylvan Awakening
            Arcbond
            Unspeakable Symbol
            Bring to Light
            Storm King's Thunder
            Day's Undoing
            Killing Wave
            Winnowing
            Phyrexian Soulgorger
            Batwing Brume
            Edge of Autumn
            Banishing Knack
            Sudden Substitution
            Command the Dreadhorde
            Roar of Challenge
            Magnetic Theft
            Twisted Image
            Exponential Growth
            Claws of Gix
            Irencrag Feat
            Abundant Harvest
            Split Decision
            Mandate of Peace
            Mistbreath Elder
            Hatred
            Role Reversal
            Contamination
            Energy Tap
            Metamorphosis
            Worst Fears
            Biorhythm
            Glasses of Urza
            Destined Confrontation
            Skyscribing
            Savage Summoning
            Wrath of the Skies
            Haunted Crossroads
            Breakthrough
            Irresistible Prey
            Rude Awakening
            Wheel of Potential
            Blinding Fog
            Sage of Ancient Lore
            Death Cloud
            Flesh Reaver
            Alchemist's Gambit
            Glorious End
            Firestorm
            Solar Blaze
            Foul-Tongue Shriek
            Stunning Reversal
            Reality Spasm
            Bioshift
            Thermal Flux
            Early Harvest
            Jinxed Choker
            Insidious Dreams
            Desecration Elemental
            Quiet Speculation
            Bite of the Black Rose
            Terrifying Presence
            Decree of Annihilation
            Natural Affinity
            Peer Pressure
            Choice of Damnations
            Crush of Tentacles
            Cerebral Vortex
            Rescue from the Underworld
            Spy Network
            Cataclysm
            Goblin Game
            Knowledge Exploitation
            Descent of the Dragons
            Reality Ripple
            Niveous Wisps
            Flame Fusillade
            Fade Away
            Magus of the Bazaar
            Jinxed Ring
            Monstrous Emergence
            Prismatic Ending
            Repel the Abominable
            Wings of Velis Vel
            Shimmering Mirage
            Timecrafting
            Sickening Dreams
            Thwart the Enemy
            Verdant Rebirth
            Repentance
            Mana Severance
            Warriors' Lesson
            Might of the Nephilim
            Sapphire Charm
            Spellbinder
            Barrage of Expendables
            Kamahl's Summons
            Drown in Filth
            Mercadia's Downfall
            Soulgorger Orgg
            Unfulfilled Desires
            Overblaze
            Gather Specimens
            Volcano Hellion
            Dragonrage
            Carrion
            Reroute
            Empty City Ruse
            Glissa Sunseeker
            Dust of Moments
            Simulacrum
            Soratami Cloudskater
            Boros Fury-Shield
            Righteousness
            Wake of Destruction
            Outmaneuver
            Echoing Ruin
            Covetous Elegy
            Firecat Blitz
            Provoke
            Reweave
            Hallow
            Sway of the Stars
            """.strip().split("\n"));

    private SmartCasts() { }

    static boolean ignoresMark(final Player ai, final SpellAbility sa) {
        final Card host = sa.getOriginalHost() != null ? sa.getOriginalHost() : sa.getHostCard();
        if (host == null || !ComputerUtilCard.isCardRemAIDeck(host)) {
            return false;
        }
        final BiPredicate<Player, String> t = test;
        final String name = host.getRules().getName();
        return t != null && t.test(ai, name) || PLAYS.contains(name) && SmartAi.on(ai, SmartAi.CASTS);
    }
}
