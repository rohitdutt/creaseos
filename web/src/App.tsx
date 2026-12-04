import { Link, NavLink, Route, Routes } from "react-router-dom";
import { useAuth } from "./auth";
import { AdminLayout, OrgDetail, OrgTree } from "./pages/Admin";
import AdminTournament from "./pages/AdminTournament";
import PlayerNew from "./pages/PlayerNew";
import PlayerSetup from "./pages/PlayerSetup";
import TeamNew from "./pages/TeamNew";
import TeamSquad from "./pages/TeamSquad";
import TournamentNew from "./pages/TournamentNew";
import Scorer from "./pages/Scorer";
import Home from "./pages/Home";
import Login from "./pages/Login";
import MatchPage from "./pages/MatchPage";
import TournamentPage from "./pages/TournamentPage";

export default function App() {
  const { me, logout } = useAuth();
  return (
    <>
      <a className="skip" href="#main">Skip to content</a>
      <header className="top">
        <div className="top-inner">
          <Link to="/" className="brand"><span aria-hidden="true" />creaseos</Link>
          <nav aria-label="Main">
            <NavLink to="/" end>Tournaments</NavLink>
            {me ? <NavLink to="/admin">Manage</NavLink> : <NavLink to="/login">Sign in</NavLink>}
          </nav>
          {me && (
            <div className="account">
              <span className="avatar" aria-hidden="true">{me.user.fullName.charAt(0).toUpperCase()}</span>
              <span className="who">{me.user.fullName}</span>
              <button onClick={logout}>Sign out</button>
            </div>
          )}
        </div>
      </header>
      <main id="main">
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/tournaments/:id" element={<TournamentPage />} />
          <Route path="/matches/:id" element={<MatchPage />} />
          <Route path="/login" element={<Login />} />
          <Route path="/admin" element={<AdminLayout />}>
            <Route index element={<OrgTree />} />
            <Route path="orgs/:orgId" element={<OrgDetail />} />
            <Route path="orgs/:orgId/players/new" element={<PlayerNew />} />
            <Route path="orgs/:orgId/players/:playerId" element={<PlayerSetup />} />
            <Route path="orgs/:orgId/tournaments/new" element={<TournamentNew />} />
            <Route path="tournaments/:id" element={<AdminTournament />} />
            <Route path="tournaments/:id/teams/new" element={<TeamNew />} />
            <Route path="tournaments/:id/teams/:teamId" element={<TeamSquad />} />
            <Route path="tournaments/:tournamentId/matches/:matchId/score" element={<Scorer />} />
          </Route>
          <Route path="*" element={<p className="muted">Page not found.</p>} />
        </Routes>
      </main>
    </>
  );
}
